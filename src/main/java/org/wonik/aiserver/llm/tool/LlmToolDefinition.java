package org.wonik.aiserver.llm.tool;

import java.util.Map;

/**
 * LLM에 알리는 함수 도구 한 개. 파라미터는 JSON Schema 객체다.
 * 이름에 없는 도구는 실행하지 않는다.
 */
public record LlmToolDefinition(String name, String description, Map<String, Object> parameters) {

	public LlmToolDefinition {
		if (name == null || !name.matches("[a-z][a-z0-9_]{0,63}")) {
			throw new IllegalArgumentException("도구 이름이 올바르지 않다");
		}
		if (description == null || description.isBlank()) {
			throw new IllegalArgumentException("도구 설명은 비어 있을 수 없다");
		}
		if (parameters == null || parameters.isEmpty()) {
			throw new IllegalArgumentException("도구 파라미터 스키마는 비어 있을 수 없다");
		}
		parameters = Map.copyOf(parameters);
	}
}
