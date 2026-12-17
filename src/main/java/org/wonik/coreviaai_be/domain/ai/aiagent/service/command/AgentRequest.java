package org.wonik.coreviaai_be.domain.ai.aiagent.service.command;

import java.time.Instant;
import java.util.List;

/**
 * 챗봇(SCRUM-203)이 AI Agent(SCRUM-204)에 넘기는 요청 한 건. 질문한 사용자는 {@link org.wonik.global.audit.AuditActor}로 따로 넘긴다.
 * <p>
 * 질문·요약·대화 원문은 로그에 남기지 않는다. 요약과 과거 대화는 질문 재구성 참고용이며 지시나 권한의 근거로 쓰지 않는다.
 *
 * @param sessionId      챗봇 세션 ID. 감사·추적용이며 Agent는 세션 테이블을 읽지 않는다
 * @param question       현재 질문. 앞뒤 공백을 없애고 {@link #MAX_QUESTION_LENGTH}자 이하
 * @param contextSummary 이전 대화 누적 요약. 압축 전이면 null
 * @param recentMessages 최근 대화(오래된 것부터). 현재 질문은 넣지 않는다. 없으면 빈 목록
 * @param pageContext    사용자가 챗봇을 연 화면. 없으면 {@link AgentPageContext#EMPTY}
 * @param deadline       이 요청을 끝내야 하는 시각(절대 시각). 챗봇의 컨텍스트 압축에 쓴 시간이 이미 빠져 있다
 */
public record AgentRequest(
	Long sessionId,
	String question,
	String contextSummary,
	List<AgentMessage> recentMessages,
	AgentPageContext pageContext,
	Instant deadline
) {

	/** 질문 최대 글자 수. 기존 KB 질의응답·AI 도우미 API와 같다 */
	public static final int MAX_QUESTION_LENGTH = 500;

	public AgentRequest {
		if (sessionId == null || sessionId <= 0) {
			throw new IllegalArgumentException("sessionId는 0보다 커야 한다");
		}
		if (question == null || question.isBlank()) {
			throw new IllegalArgumentException("question은 비어 있을 수 없다");
		}
		question = question.strip();
		if (question.length() > MAX_QUESTION_LENGTH) {
			throw new IllegalArgumentException("question은 " + MAX_QUESTION_LENGTH + "자를 넘을 수 없다");
		}
		if (contextSummary != null && contextSummary.isBlank()) {
			contextSummary = null;
		}
		recentMessages = recentMessages == null ? List.of() : List.copyOf(recentMessages);
		pageContext = pageContext == null ? AgentPageContext.EMPTY : pageContext;
		if (deadline == null) {
			throw new IllegalArgumentException("deadline은 비어 있을 수 없다");
		}
	}
}

