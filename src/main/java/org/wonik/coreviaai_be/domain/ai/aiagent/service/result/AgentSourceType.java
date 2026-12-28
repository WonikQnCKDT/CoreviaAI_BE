package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

/**
 * AI Agent 답변의 출처 종류(SCRUM-204). FE는 이 값과 {@link AgentSource#sourceId()}로 원본 화면 링크를 만든다.
 * <p>
 * 값마다 sourceId가 가리키는 원본이 다르므로 섞어 쓰지 않는다. 링크를 연 뒤의 권한은 원본 API가 그때 다시 확인한다.
 * 의미 검색 저장소의 document_chunks.source_type과 같은 값일 필요는 없다(그쪽은 색인용, 이쪽은 화면 링크용).
 */
public enum AgentSourceType {

	/** 지식 허브 문서. sourceId = 지식 허브 등록 ID(knowledge_hub_registrations.id). 노트 ID가 아니다 */
	KB,

	/** 관리자가 직접 쓴 지식 허브 전사 공용 문서(회사 노트). sourceId = notes.id. 등록 ID가 아니라서 KB와 섞지 않는다 */
	COMPANY_NOTE,

	/** 노트. sourceId = notes.id */
	NOTE,

	/** 프로젝트 파일. sourceId = files.id */
	FILE,

	/** 개인 일정. sourceId = personal_events.id */
	PERSONAL_EVENT,

	/** 프로젝트 일정. sourceId = project_calendar_events.id */
	PROJECT_EVENT,

	/** 업무. sourceId = wbs_tasks.id */
	TASK,

	/** 개인 할 일. sourceId = personal_todos.id */
	PERSONAL_TODO,

	/** 마일스톤. sourceId = milestones.id */
	MILESTONE,

	/** 회의록. sourceId = meetings.id */
	MEETING,

	/** 업무일지. sourceId = worklogs.id */
	WORKLOG
}

