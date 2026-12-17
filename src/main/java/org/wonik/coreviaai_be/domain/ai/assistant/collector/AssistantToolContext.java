package org.wonik.coreviaai_be.domain.ai.assistant.collector;

import org.springframework.ai.chat.model.ToolContext;

/** {@code @Tool} 메서드가 모델 인자 대신 서버 컨텍스트에서 질문자와 수집기를 읽게 한다. */
public final class AssistantToolContext {

	private AssistantToolContext() {
	}

	public static Long userId(final ToolContext toolContext) {
		if (toolContext == null) {
			return null;
		}
		final Object value = toolContext.getContext().get(ToolContextKeys.USER_ID);
		if (!(value instanceof Long userId) || userId <= 0) {
			return null;
		}
		return userId;
	}

	public static ToolCallCollector collector(final ToolContext toolContext) {
		final Object value = toolContext == null ? null : toolContext.getContext().get(ToolContextKeys.COLLECTOR);
		if (!(value instanceof ToolCallCollector collector)) {
			throw new IllegalStateException("도구 수집기가 없다");
		}
		return collector;
	}
}
