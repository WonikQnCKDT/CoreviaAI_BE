package org.wonik.coreviaai_be.domain.assistant.tool.read.calendar;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.assistant.tool.read.NotConnectedReadTool;

/** 일정 조회 도구 자리. 실제 조회는 이후 이슈에서 권한 정책과 함께 연결한다. */
@Component
public class SearchCalendarTool extends NotConnectedReadTool {

	public SearchCalendarTool() {
		super(AgentToolNames.SEARCH_CALENDAR, "질문자의 일정을 검색합니다. 아직 조회 구현이 연결되어 있지 않습니다.");
	}
}
