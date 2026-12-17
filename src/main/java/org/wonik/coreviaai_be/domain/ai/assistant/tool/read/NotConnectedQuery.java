package org.wonik.coreviaai_be.domain.ai.assistant.tool.read;

import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;

/** 아직 조회가 연결되지 않은 읽기 도구의 공통 응답. */
public final class NotConnectedQuery {

	private NotConnectedQuery() {
	}

	public static String answer(final String query, final ToolContext toolContext) {
		AssistantToolContext.collector(toolContext).markNotConnected();
		if (ToolResponses.text(query) == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		return ToolResponses.notConnected();
	}
}
