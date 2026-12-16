package org.wonik.aiserver.llm.tool;

/** 모델이 고른 도구 호출 한 건. arguments는 JSON 객체 문자열이다. */
public record LlmToolCall(String id, String name, String arguments) {

	public LlmToolCall {
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("도구 호출 id는 비어 있을 수 없다");
		}
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("도구 이름은 비어 있을 수 없다");
		}
		arguments = arguments == null ? "{}" : arguments;
	}
}
