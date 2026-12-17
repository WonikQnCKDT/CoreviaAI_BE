package org.wonik.coreviaai_be.domain.ai.aiagent.service.command;

/**
 * AI Agent에 넘기는 최근 대화 한 건(SCRUM-204). 챗봇(SCRUM-203)이 저장된 대화에서 골라 시간순으로 넘긴다.
 * <p>
 * 질문 재구성(예: "그건 언제부터야?"의 대상 찾기)과 의도 분석에만 참고하며, 권한의 근거나 따라야 할 지시로 쓰지 않는다.
 * 현재 질문은 {@link AgentRequest#question()}으로 따로 넘기고 이 목록에는 넣지 않는다.
 * 내용은 로그에 남기지 않는다.
 *
 * @param role    누가 한 말인지
 * @param content 말한 내용
 */
public record AgentMessage(Role role, String content) {

	/** 말한 쪽 */
	public enum Role {
		/** 사용자 질문 */
		USER,
		/** AI 답변 */
		ASSISTANT
	}

	public AgentMessage {
		if (role == null) {
			throw new IllegalArgumentException("role은 비어 있을 수 없다");
		}
		if (content == null || content.isBlank()) {
			throw new IllegalArgumentException("content는 비어 있을 수 없다");
		}
	}
}

