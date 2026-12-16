package org.wonik.aiserver.domain.task;

import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 요청 한 번에 업무 구체화 초안을 만든다. 저장 시 자동 실행이나 대화형 재생성은 없다.
 * 호출은 30초를 넘기면 AI_TIMEOUT이고, JSON이 아니면 한 번만 다시 호출한다.
 */
@Service
public class TaskElaborationGenerator {

	private final TaskElaborationParser parser;
	private final ChatModel chatModel;

	public TaskElaborationGenerator(final TaskElaborationParser parser, final ChatModel chatModel) {
		this.parser = parser;
		this.chatModel = chatModel;
	}

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public TaskElaborationContent generate(final TaskElaborationSource source) {
		final String systemPrompt = TaskElaborationPrompt.system();
		final String userPrompt = TaskElaborationPrompt.user(source);
		final Map<String, Object> schema = TaskElaborationPrompt.schema();
		final String first = call(systemPrompt, userPrompt, schema);
		try {
			return parser.parse(first);
		} catch (final CustomException failure) {
			if (failure.getErrorCode() != ErrorCode.AI_GENERATION_FAILED) {
				throw failure;
			}
		}
		return parser.parse(call(systemPrompt, userPrompt, schema));
	}

	private String call(final String systemPrompt, final String userPrompt, final Map<String, Object> schema) {
		final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
			final Thread thread = new Thread(task, "task-elaboration");
			thread.setDaemon(true);
			return thread;
		});
		final Future<String> future = executor.submit(
			() -> AiPrompt.text(chatModel.call(AiPrompt.of(AiFeature.TASK_ELABORATION, systemPrompt, userPrompt, schema))));
		try {
			return future.get(30, TimeUnit.SECONDS);
		} catch (final TimeoutException ex) {
			future.cancel(true);
			throw new CustomException(ErrorCode.AI_TIMEOUT, ex);
		} catch (final InterruptedException ex) {
			future.cancel(true);
			Thread.currentThread().interrupt();
			throw new CustomException(ErrorCode.AI_NOT_READY, ex);
		} catch (final ExecutionException ex) {
			future.cancel(true);
			final Throwable cause = ex.getCause();
			if (cause instanceof RuntimeException runtime) {
				throw runtime;
			}
			if (cause instanceof Error error) {
				throw error;
			}
			throw new CustomException(ErrorCode.AI_NOT_READY, cause);
		} finally {
			executor.shutdownNow();
		}
	}
}
