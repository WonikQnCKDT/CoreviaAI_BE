package org.wonik.aiserver.domain.meeting.policy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * LLM이 돌려준 글에서 JSON을 꺼내 {@link AiMeetingSummaryResult}로 바꾼다. 모양(형식)만 확인하고, 길이·개수·담당자 같은
 * 내용 검증은 하지 않는다. 형식이 틀리면 502 {@code AI_GENERATION_FAILED}다.
 * <p>
 * LLM 답 원문이 오류 메시지나 로그에 남지 않도록, 원인 예외(JSON 오류 메시지에 원문 일부가 들어간다)는 붙이지 않는다.
 * <p>
 * LLM의 글 → [답 읽기: Parser] → 결과 표 → [결과 검사: Validator] → 통과하면 업무 모듈로
 */
@Component
public class MeetingSummaryResponseParser {

	private final JsonMapper jsonMapper;

	public MeetingSummaryResponseParser(final JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	/**
	 * @param llmText LLM이 돌려준 글. JSON 앞뒤에 설명이나 코드블록 표시가 붙어 있어도 된다
	 */
	public AiMeetingSummaryResult parse(final String llmText) {
		JsonNode root = readRoot(llmText);

		JsonNode summaryNode = root.get("summary");
		if (!isPresent(summaryNode)) {
			throw failed();
		}
		String summary = text(summaryNode);

		List<AiMeetingActionItem> actionItems = new ArrayList<>();
		for (JsonNode itemNode : arrayOrEmpty(root.get("actionItems"))) {
			actionItems.add(toActionItem(itemNode));
		}

		return new AiMeetingSummaryResult(
			summary,
			stringList(root.get("decisions")),
			actionItems,
			stringList(root.get("warnings")));
	}

	/** 첫 '{'부터 마지막 '}'까지만 잘라 읽는다. 앞뒤 설명이나 ```json 표시는 버린다. */
	private JsonNode readRoot(final String llmText) {
		if (llmText == null || llmText.isBlank()) {
			throw failed();
		}
		int start = llmText.indexOf('{');
		int end = llmText.lastIndexOf('}');
		if (start < 0 || end < start) {
			throw failed();
		}
		JsonNode root;
		try {
			root = jsonMapper.readTree(llmText.substring(start, end + 1));
		} catch (JacksonException e) {
			throw failed();
		}
		if (root == null || !root.isObject()) {
			throw failed();
		}
		return root;
	}

	private AiMeetingActionItem toActionItem(final JsonNode node) {
		if (node == null || !node.isObject()) {
			throw failed();
		}
		return new AiMeetingActionItem(
			text(node.get("content")),
			longValue(node.get("assigneeUserId")),
			date(node.get("dueDate")));
	}

	private static boolean isPresent(final JsonNode node) {
		return node != null && !node.isNull();
	}

	/** null이거나, LLM이 자주 쓰는 빈 문자열·"null" 글자는 값이 없는 것으로 본다. */
	private static boolean isEmptyValue(final JsonNode node) {
		if (!isPresent(node)) {
			return true;
		}
		return node.isString() && (node.asString().isBlank() || "null".equalsIgnoreCase(node.asString().trim()));
	}

	/** 없거나 null이면 빈 목록처럼 다루고, 있는데 배열이 아니면 형식 오류다. */
	private static Iterable<JsonNode> arrayOrEmpty(final JsonNode node) {
		if (!isPresent(node)) {
			return List.of();
		}
		if (!node.isArray()) {
			throw failed();
		}
		return node;
	}

	private static List<String> stringList(final JsonNode node) {
		List<String> values = new ArrayList<>();
		for (JsonNode item : arrayOrEmpty(node)) {
			if (!item.isString()) {
				throw failed();
			}
			values.add(item.asString());
		}
		return values;
	}

	/** 문자열이거나 null만 받는다. 숫자나 객체가 오면 형식 오류다. */
	private static String text(final JsonNode node) {
		if (!isPresent(node)) {
			return null;
		}
		if (!node.isString()) {
			throw failed();
		}
		return node.asString();
	}

	/** 정수(11), 11.0, "11"을 받는다. 11.5처럼 소수가 남는 값이나 숫자가 아닌 글은 형식 오류다. */
	private static Long longValue(final JsonNode node) {
		if (isEmptyValue(node)) {
			return null;
		}
		BigDecimal value;
		if (node.isNumber()) {
			value = node.decimalValue();
		} else if (node.isString()) {
			try {
				value = new BigDecimal(node.asString().trim());
			} catch (NumberFormatException e) {
				throw failed();
			}
		} else {
			throw failed();
		}
		try {
			return value.longValueExact();
		} catch (ArithmeticException e) {
			throw failed();
		}
	}

	/** YYYY-MM-DD 문자열만 받는다. */
	private static LocalDate date(final JsonNode node) {
		if (isEmptyValue(node)) {
			return null;
		}
		if (!node.isString()) {
			throw failed();
		}
		try {
			return LocalDate.parse(node.asString().trim());
		} catch (DateTimeParseException e) {
			throw failed();
		}
	}

	private static CustomException failed() {
		return new CustomException(ErrorCode.AI_GENERATION_FAILED);
	}
}
