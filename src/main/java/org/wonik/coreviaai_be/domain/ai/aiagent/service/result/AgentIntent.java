package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

/**
 * AI Agent가 판단한 질문 의도(SCRUM-204). 결과에 담아 챗봇의 로그·화면 참고용으로 돌려준다.
 * <p>
 * 의도는 처리 경로를 고르는 데만 쓰며 권한의 근거가 아니다. 자료마다 원본 정책으로 권한을 다시 확인한다.
 * 로그에는 이 값만 남기고 질문 원문은 남기지 않는다.
 */
public enum AgentIntent {

	/** 지식 허브 승인 문서 검색 (예: 회사 규정 찾아줘) */
	KB_SEARCH,

	/** 접근 가능한 노트 검색 (예: 지난번 회의 노트 찾아줘) */
	NOTE_SEARCH,

	/** 접근 가능한 프로젝트 파일 검색 (예: 중간보고 자료 어디 있어?) */
	FILE_SEARCH,

	/** 개인·프로젝트 일정 조회 (예: 이번 주 일정 뭐야?) */
	CALENDAR_QUERY,

	/** 업무·마일스톤 조회 (예: 내 마감 업무 알려줘) */
	TASK_QUERY,

	/** 업무일지 요약 (기존 요약 기능 재사용) */
	WORKLOG_SUMMARY,

	/** 노트 요약 (기존 요약 기능 재사용) */
	NOTE_SUMMARY,

	/** 주간보고서 초안 (기존 생성 기능 재사용) */
	WEEKLY_REPORT,

	/** 노트 저장 제안. 실제 저장은 사용자 확인 후 챗봇이 한다 */
	SAVE_NOTE,

	/** 여러 의도가 섞인 요청 (예: 자료 찾아서 정리하고 보고서 만들기) */
	COMPOSITE,

	/** 현재 기능으로 처리할 수 없는 요청 */
	UNSUPPORTED
}
