package org.wonik.aiserver.domain.chat.api;

/** 답변 생성기가 도구 사용으로 나눈 의도. 권한 판정의 근거가 아니다. */
public enum AssistantIntent {
	KB_SEARCH,
	NOTE_SEARCH,
	TASK_QUERY,
	CALENDAR_QUERY,
	WORKLOG_QUERY,
	PROJECT_QUERY,
	MEETING_QUERY,
	DOCUMENT_READ,
	SAVE_NOTE,
	GENERAL
}
