package org.wonik.aiserver.llm.tool;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.LlmClient;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 도구 호출 실행 루프. 모델이 도구를 고르면 실행 결과를 대화에 붙이고, 글자 답이 나올 때까지 반복한다.
 * 라운드 수와 같은 호출의 반복을 제한한다. 일시 오류 재시도는 {@link LlmClient}만 한다.
 */
@Component
public class ChatAgent {

	public static final int MAX_ROUNDS = 4;

	private final LlmClient llmClient;
	private final ToolResultLimiter limiter;
	private final Clock clock;

	public ChatAgent(final LlmClient llmClient, final ToolResultLimiter limiter, final Clock clock) {
		this.llmClient = llmClient;
		this.limiter = limiter;
		this.clock = clock;
	}

	public LlmCompletion run(
		final AiFeature feature,
		final List<LlmChatMessage> messages,
		final List<LlmToolDefinition> tools,
		final AgentToolExecutor executor,
		final Instant deadline,
		final LlmDeltaListener deltaListener,
		final ToolRoundListener roundListener
	) {
		if (executor == null) {
			throw new IllegalArgumentException("executor는 비어 있을 수 없다");
		}
		final List<LlmChatMessage> dialogue = new ArrayList<>(messages);
		final Set<String> seenCalls = new HashSet<>();
		final LlmDeltaListener listener = deltaListener == null ? LlmDeltaListener.NONE : deltaListener;
		LlmCompletion last = null;
		for (int round = 0; round < MAX_ROUNDS; round++) {
			checkDeadline(deadline);
			if (roundListener != null && roundListener.isCancelled()) {
				throw new CustomException(ErrorCode.AI_TIMEOUT);
			}
			final boolean toolsOpen = tools != null && !tools.isEmpty() && round < MAX_ROUNDS - 1;
			last = llmClient.complete(new LlmCompletionRequest(
				feature,
				dialogue,
				toolsOpen ? tools : List.of(),
				toolsOpen ? LlmToolChoice.AUTO : null,
				deadline,
				listener));
			if (!last.hasToolCalls()) {
				if (last.content().isBlank()) {
					throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
				}
				return last;
			}
			dialogue.add(LlmChatMessage.assistant(last.content(), last.toolCalls()));
			for (final LlmToolCall call : last.toolCalls()) {
				if (roundListener != null) {
					notifyTool(roundListener, call.name());
				}
				final String key = call.name() + "\n" + call.arguments();
				final String raw = seenCalls.add(key)
					? executor.execute(call.name(), call.arguments())
					: "{\"error\":\"REPEATED_TOOL_CALL\"}";
				dialogue.add(LlmChatMessage.tool(call.id(), limiter.limit(raw)));
			}
		}
		if (last == null || last.content().isBlank()) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		return last;
	}

	private void checkDeadline(final Instant deadline) {
		if (deadline != null && !clock.instant().isBefore(deadline)) {
			throw new CustomException(ErrorCode.AI_TIMEOUT);
		}
	}

	private static void notifyTool(final ToolRoundListener listener, final String name) {
		try {
			listener.onTool(name);
		} catch (RuntimeException ignored) {
			// 진행 알림 실패가 도구 실행을 막지 않는다.
		}
	}

	/** 도구를 고른 순간과 취소 여부. 본문은 받지 않는다. */
	public interface ToolRoundListener {
		void onTool(String name);

		default boolean isCancelled() {
			return false;
		}
	}
}
