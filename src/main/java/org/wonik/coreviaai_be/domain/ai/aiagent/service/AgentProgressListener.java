package org.wonik.coreviaai_be.domain.ai.aiagent.service;

/**
 * AI Agent의 진행 상태를 챗봇에 알리는 통로(SCRUM-204). 챗봇(SCRUM-203)이 구현해서 {@link AiAgentService}에 넘긴다.
 * <p>
 * 규칙
 * <ul>
 *   <li>Agent는 단계가 바뀔 때 {@link #onStage(AgentStage)}를 부른다. 같은 단계를 여러 번 알릴 수도 있다.</li>
 *   <li>최종 답변은 이 통로로 보내지 않고 {@link AiAgentService#answer}의 반환값으로 한 번만 돌려준다.</li>
 *   <li>여기서 예외가 나도(SSE 전송 실패, 연결 끊김 등) Agent는 무시하고 끝까지 처리한다.</li>
 *   <li>단계 값만 전달하며 질문·문서 본문·인증 정보는 담지 않는다.</li>
 * </ul>
 */
public interface AgentProgressListener {

	/** 아무 일도 하지 않는 통로. 진행 상태가 필요 없는 호출이나 테스트에서 쓴다. */
	AgentProgressListener NONE = stage -> {
	};

	/**
	 * 진행 단계가 바뀌었음을 알린다. 빠르게 반환해야 하며 오래 걸리는 작업을 하지 않는다.
	 *
	 * @param stage 지금 진행 중인 단계
	 */
	void onStage(AgentStage stage);

	/**
	 * 최종 답변의 글자 조각. 화면 스트리밍용이며 최종 답은 여전히 {@link AiAgentService#answer} 반환값이다.
	 * 기본 구현은 조각을 무시한다.
	 */
	default void onAnswerDelta(String text) {
	}

	/**
	 * 요청을 그만둬도 되는지 알려 준다. true면 Agent는 다음 단계에 들어가기 전에 멈추고 AI_TIMEOUT(504)으로 끝낸다.
	 * 이미 진행 중인 LLM 호출은 중간에 끊지 않는다.
	 * 현재 합의는 SSE 연결이 끊겨도 끝까지 생성해 저장하는 것이라 기본값은 false다(나중에 취소 기능을 위해 남겨 둠).
	 *
	 * @return 그만둬도 되면 true
	 */
	default boolean isCancelled() {
		return false;
	}
}

