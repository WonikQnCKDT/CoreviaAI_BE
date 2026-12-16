package org.wonik.aiserver.llm.tool;

/**
 * 모델이 고른 도구를 실행하는 창구. 구현은 업무 모듈에 두고, 이 모듈은 이름과 인자 문자열만 넘긴다.
 * 사용자 ID는 인자 JSON이 아니라 구현이 가진 인증 컨텍스트에서 꺼낸다.
 */
public interface AgentToolExecutor {

	/**
	 * @param name          등록된 도구 이름
	 * @param argumentsJson JSON 객체 문자열
	 * @return 모델에게 돌려줄 JSON 문자열
	 */
	String execute(String name, String argumentsJson);
}
