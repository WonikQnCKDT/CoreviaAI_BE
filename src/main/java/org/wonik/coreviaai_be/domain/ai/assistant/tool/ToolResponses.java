package org.wonik.coreviaai_be.domain.ai.assistant.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

	/**
	 * 목록과 함께 조회 조건(예: 실제로 조회한 기간, 남은 결과 여부)을 돌려준다.
	 * 모델이 "어느 범위를 봤는지"를 답에 밝힐 수 있게 하려는 것이다. meta에 status·items 키는 넣지 않는다.
	 */
	public static String ok(final List<Map<String, Object>> items, final Map<String, Object> meta) {
		final Map<String, Object> body = new LinkedHashMap<>();
		body.put("status", "OK");
		body.putAll(meta);
		body.put("items", items);
		return JSON.writeValueAsString(body);
	}

	public static String notConnected() {
		return JSON.writeValueAsString(Map.of("status", "NOT_CONNECTED", "items", List.of()));
	}

	public static String error(final String code) {
		return JSON.writeValueAsString(Map.of("error", code));
	}

	public static String text(final String value) {
		if (value == null) {
			return null;
		}
		final String stripped = value.strip();
		if (stripped.isEmpty() || stripped.length() > MAX_QUERY_LENGTH) {
			return null;
		}
		return stripped;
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
