package org.wonik.coreviaai_be.domain.assistant.tool.read.worklog;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.assistant.tool.read.NotConnectedReadTool;

/** 업무일지 조회 도구 자리. 실제 조회는 이후 이슈에서 권한 정책과 함께 연결한다. */
@Component
public class SearchWorklogsTool extends NotConnectedReadTool {

	public SearchWorklogsTool() {
		super(AgentToolNames.SEARCH_WORKLOGS, "질문자가 볼 수 있는 업무일지를 검색합니다. 아직 조회 구현이 연결되어 있지 않습니다.");
	}
}
