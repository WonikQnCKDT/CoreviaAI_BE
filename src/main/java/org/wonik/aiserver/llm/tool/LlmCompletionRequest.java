package org.wonik.aiserver.llm.tool;

import java.time.Instant;
import java.util.List;

import org.wonik.aiserver.llm.AiFeature;

/**
 * 도구 선택과 SSE 스트리밍이 가능한 완료 요청.
 * deadline이 있으면 그 시각을 넘기지 않는다. 없으면 클라이언트 설정의 전체 제한을 쓴다.
 */
public record LlmCompletionRequest(
	AiFeature feature,
	List<LlmChatMessage> messages,
	List<LlmToolDefinition> tools,
	LlmToolChoice toolChoice,
	Instant deadline,
	LlmDeltaListener deltaListener
) {

	public LlmCompletionRequest {
		if (feature == null) {
			throw new IllegalArgumentException("feature는 비어 있을 수 없다");
		}
		if (messages == null || messages.isEmpty()) {
			throw new IllegalArgumentException("messages는 비어 있을 수 없다");
		}
		messages = List.copyOf(messages);
		tools = tools == null ? List.of() : List.copyOf(tools);
		if (tools.isEmpty()) {
			toolChoice = null;
		} else if (toolChoice == null) {
			toolChoice = LlmToolChoice.AUTO;
		}
		if (deltaListener == null) {
			deltaListener = LlmDeltaListener.NONE;
		}
	}
}
