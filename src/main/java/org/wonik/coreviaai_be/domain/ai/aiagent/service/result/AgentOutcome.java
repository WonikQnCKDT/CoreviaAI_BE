package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

/**
 * AI Agent 처리 결과의 종류(SCRUM-204). 챗봇은 이 값에 따라 화면 표시와 후속 처리를 정한다.
 * <p>
 * 모두 정상 처리 결과다. 모델·외부 서비스 장애나 시간 초과는 이 값으로 숨기지 않고
 * {@code CustomException}(503 AI_NOT_READY, 504 AI_TIMEOUT, 502 AI_GENERATION_FAILED)으로 알린다.
 */
public enum AgentOutcome {

	/** 답변했다. 근거로 쓴 자료가 있으면 출처를 함께 돌려준다 */
	ANSWERED,

	/** 조회는 정상이었지만 관련 근거가 없다. 자료에 없는 사실을 지어내지 않는다 */
	NO_EVIDENCE,

	/** 사용자 확인이 필요한 저장 제안이 있다. 확인 전에는 아무것도 바꾸지 않는다 */
	NEEDS_CONFIRMATION,

	/** 현재 기능으로 처리할 수 없는 요청이다. 지원 범위를 안내한다 */
	UNSUPPORTED
}
