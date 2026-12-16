package org.wonik.coreviaai_be.domain.ai.aiagent.service;

/**
 * AI Agent가 질문을 처리하는 진행 단계(SCRUM-204). {@link AgentProgressListener}로 챗봇에 알린다.
 * <p>
 * 챗봇은 이 값을 SSE 진행 이벤트로 바꿔 화면에 보여 준다. 단계 이름만 전달하며 질문·문서 본문·인증 정보는 담지 않는다.
 * 모든 단계를 반드시 거치는 것은 아니다(예: 저장 제안만 하는 요청은 SEARCHING을 건너뛸 수 있다).
 */
public enum AgentStage {

	/** 질문 재구성·의도 분석 중 */
	ANALYZING,

	/** 자료 검색 중(KB·노트·파일 의미 검색, 일정·업무 조회) */
	SEARCHING,

	/** 기존 기능 도구 실행 중(업무일지 요약, 노트 요약, 주간보고서 초안 등) */
	TOOL_EXECUTING,

	/** 최종 답변 생성 중 */
	GENERATING,

	/** 답변의 출처·근거 확인 중 */
	VERIFYING
}

