package org.wonik.aiserver.llm.tool;

import java.util.List;

/** 스트리밍 응답을 모은 한 라운드 결과. 도구 호출이면 content는 비어 있을 수 있다. */
public record LlmCompletion(String content, List<LlmToolCall> toolCalls, String finishReason) {

	public LlmCompletion {
		content = content == null ? "" : content;
		toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
		finishReason = finishReason == null ? "" : finishReason;
	}

	public boolean hasToolCalls() {
		return !toolCalls.isEmpty();
	}
}
