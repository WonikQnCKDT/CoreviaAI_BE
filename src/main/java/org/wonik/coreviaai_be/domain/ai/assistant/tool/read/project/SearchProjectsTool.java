package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.NotConnectedQuery;

/** 프로젝트 조회 도구 자리. 실제 조회는 이후 이슈에서 권한 정책과 함께 연결한다. */
@Component
public class SearchProjectsTool {

	@Tool(name = AgentToolNames.SEARCH_PROJECTS, description = "질문자가 볼 수 있는 프로젝트를 검색합니다. 아직 조회 구현이 연결되어 있지 않습니다.")
	public String searchProjects(
		@ToolParam(description = "검색할 내용") final String query,
		final ToolContext toolContext
	) {
		return NotConnectedQuery.answer(query, toolContext);
	}
}
