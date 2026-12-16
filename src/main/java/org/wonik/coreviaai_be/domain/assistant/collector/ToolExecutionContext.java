package org.wonik.coreviaai_be.domain.assistant.collector;

import org.wonik.coreviaai_be.domain.aiagent.service.command.AgentPageContext;

/**
 * 도구 한 번 실행의 서버 컨텍스트. {@link ToolContextKeys}에 해당하는 값은 여기 있고, 모델 인자에는 없다.
 */
public record ToolExecutionContext(
	Long userId,
	Long sessionId,
	AgentPageContext pageContext,
	ToolCallCollector collector
) {

	public ToolExecutionContext {
		if (userId == null || userId <= 0) {
			throw new IllegalArgumentException("userId는 0보다 커야 한다");
		}
		if (collector == null) {
			throw new IllegalArgumentException("collector는 비어 있을 수 없다");
		}
		if (pageContext == null) {
			pageContext = AgentPageContext.EMPTY;
		}
	}
}
