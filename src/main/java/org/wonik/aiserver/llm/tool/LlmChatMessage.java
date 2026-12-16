package org.wonik.aiserver.llm.tool;

import java.util.List;

/**
 * 도구 호출을 포함한 대화 한 턴. role은 system, user, assistant, tool 중 하나다.
 */
public record LlmChatMessage(String role, String content, String toolCallId, List<LlmToolCall> toolCalls) {

	public LlmChatMessage {
		if (role == null || role.isBlank()) {
			throw new IllegalArgumentException("role은 비어 있을 수 없다");
		}
		toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
		if ("tool".equals(role) && (toolCallId == null || toolCallId.isBlank())) {
			throw new IllegalArgumentException("tool 메시지는 toolCallId가 필요하다");
		}
		if (content == null) {
			content = "";
		}
	}

	public static LlmChatMessage system(final String content) {
		return new LlmChatMessage("system", content, null, List.of());
	}

	public static LlmChatMessage user(final String content) {
		return new LlmChatMessage("user", content, null, List.of());
	}

	public static LlmChatMessage assistant(final String content, final List<LlmToolCall> toolCalls) {
		return new LlmChatMessage("assistant", content, null, toolCalls);
	}

	public static LlmChatMessage tool(final String toolCallId, final String content) {
		return new LlmChatMessage("tool", content, toolCallId, List.of());
	}
}
