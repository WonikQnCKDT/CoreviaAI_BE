package org.wonik.coreviaai_be.domain.assistant.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 도구가 모델에게 돌려주는 JSON. 오류 코드만 담고 예외 메시지나 원문은 넣지 않는다. */
public final class ToolResponses {

	static final int MAX_QUERY_LENGTH = 200;
	static final int EXCERPT_LENGTH = 400;

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private ToolResponses() {
	}

	public static String ok(final List<Map<String, Object>> items) {
		final Map<String, Object> body = new LinkedHashMap<>();
		body.put("status", "OK");
		body.put("items", items);
		return JSON.writeValueAsString(body);
	}

	public static String notConnected() {
		return JSON.writeValueAsString(Map.of("status", "NOT_CONNECTED", "items", List.of()));
	}

	public static String error(final String code) {
		return JSON.writeValueAsString(Map.of("error", code));
	}

	public static String text(final JsonNode arguments, final String field) {
		final JsonNode node = arguments == null ? null : arguments.get(field);
		if (node == null || !node.isTextual()) {
			return null;
		}
		final String value = node.asString().strip();
		if (value.isEmpty() || value.length() > MAX_QUERY_LENGTH) {
			return null;
		}
		return value;
	}

	public static String excerpt(final String content) {
		if (content == null) {
			return "";
		}
		final String stripped = content.strip();
		return stripped.length() <= EXCERPT_LENGTH ? stripped : stripped.substring(0, EXCERPT_LENGTH);
	}

	public static String likePattern(final String query) {
		final String escaped = query.toLowerCase(java.util.Locale.ROOT)
			.replace("\\", "\\\\")
			.replace("%", "\\%")
			.replace("_", "\\_");
		return "%" + escaped + "%";
	}
}
