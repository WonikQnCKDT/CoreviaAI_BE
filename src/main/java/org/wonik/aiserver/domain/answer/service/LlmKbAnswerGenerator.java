package org.wonik.aiserver.domain.answer.service;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerResult;
import org.wonik.aiserver.domain.answer.api.KbAnswerGenerator;
import org.wonik.aiserver.domain.answer.policy.KbAnswerResponseParser;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * LLM으로 지식 허브 질문의 답을 만든다(FR-KB-03). 질문 만들기 → LLM 호출 → 답 읽기·검사 순서로 진행한다.
 * LLM 호출 오류(503/504)와 답 오류(502)는 각 부품이 던지는 CustomException을 그대로 전달한다.
 * 질문이나 문서가 비어 있으면 질문을 만들 수 없어 IllegalArgumentException이 난다(업무 모듈이 먼저 걸러야 한다).
 * <p>
 * 답변은 30초 안에 돌려줘야 한다(NFR-03). LLM 호출은 별도 스레드에서 돌리고 {@link #LLM_TIME_LIMIT}이 지나면
 * 기다리기를 멈추고 호출을 중단시킨 뒤 504(AI_TIMEOUT)를 던진다. 근거 문서 검색과 감사 기록에 쓸 시간을 남기려고
 * 30초보다 조금 짧게 잡았다.
 */
@Service
public class LlmKbAnswerGenerator implements KbAnswerGenerator {

	/** 전체 30초 중 문서 검색·감사 기록에 2초를 남기고 LLM 호출에 줄 수 있는 시간 */
	static final Duration LLM_TIME_LIMIT = Duration.ofSeconds(28);

	/** 동시에 진행할 수 있는 LLM 호출 수. 넘으면 새 요청은 503으로 거절한다 */
	private static final int MAX_CONCURRENT_CALLS = 16;

	private final KbPromptBuilder promptBuilder;
	private final ChatModel chatModel;
	private final KbAnswerResponseParser responseParser;
	private final Duration llmTimeLimit;
	private final ExecutorService executor;

	@Autowired
	public LlmKbAnswerGenerator(
		final KbPromptBuilder promptBuilder,
		final ChatModel chatModel,
		final KbAnswerResponseParser responseParser) {
		this(promptBuilder, chatModel, responseParser, LLM_TIME_LIMIT);
	}

	/** 테스트에서 짧은 제한 시간을 끼우기 위한 생성자 */
	LlmKbAnswerGenerator(
		final KbPromptBuilder promptBuilder,
		final ChatModel chatModel,
		final KbAnswerResponseParser responseParser,
		final Duration llmTimeLimit) {
		if (llmTimeLimit.isZero() || llmTimeLimit.isNegative()) {
			throw new IllegalArgumentException("LLM 제한 시간은 0보다 커야 한다");
		}
		this.promptBuilder = promptBuilder;
		this.chatModel = chatModel;
		this.responseParser = responseParser;
		this.llmTimeLimit = llmTimeLimit;
		this.executor = newExecutor();
	}

	@Override
	public AiKbAnswerResult answer(final AiKbAnswerRequest request) {
		final String systemPrompt = promptBuilder.systemPrompt();
		final String userPrompt = promptBuilder.userPrompt(request);

		final String llmText = callWithTimeLimit(systemPrompt, userPrompt);

		return responseParser.parse(request, llmText);
	}

	/** LLM 호출을 별도 스레드에서 돌리고 제한 시간 안에 끝나지 않으면 중단시킨다. */
	private String callWithTimeLimit(final String systemPrompt, final String userPrompt) {
		final Future<String> call;
		try {
			call = executor.submit(() -> AiPrompt.text(chatModel.call(AiPrompt.of(AiFeature.KB_ANSWER, systemPrompt, userPrompt))));
		} catch (final RejectedExecutionException e) {
			throw new CustomException(ErrorCode.AI_NOT_READY, e);
		}

		try {
			return call.get(llmTimeLimit.toMillis(), TimeUnit.MILLISECONDS);
		} catch (final TimeoutException e) {
			call.cancel(true);
			throw new CustomException(ErrorCode.AI_TIMEOUT, e);
		} catch (final InterruptedException e) {
			call.cancel(true);
			Thread.currentThread().interrupt();
			throw new CustomException(ErrorCode.AI_NOT_READY, e);
		} catch (final ExecutionException e) {
			final Throwable cause = e.getCause();
			if (cause instanceof RuntimeException runtimeError) {
				throw runtimeError;
			}
			if (cause instanceof Error error) {
				throw error;
			}
			throw new CustomException(ErrorCode.AI_NOT_READY, cause);
		}
	}

	private static ExecutorService newExecutor() {
		final AtomicInteger sequence = new AtomicInteger();
		final ThreadFactory threadFactory = task -> {
			final Thread thread = new Thread(task, "kb-llm-call-" + sequence.incrementAndGet());
			thread.setDaemon(true);
			return thread;
		};
		return new ThreadPoolExecutor(0, MAX_CONCURRENT_CALLS, 30, TimeUnit.SECONDS,
			new SynchronousQueue<>(), threadFactory);
	}
}
