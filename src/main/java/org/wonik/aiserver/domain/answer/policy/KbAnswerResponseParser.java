package org.wonik.aiserver.domain.answer.policy;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerResult;
import org.wonik.aiserver.domain.answer.api.AiKbDocument;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * LLM이 돌려준 글에서 JSON을 꺼내 {@link AiKbAnswerResult}로 바꾸고, 업무 모듈이 받아 줄 수 있는 모양인지 함께 검사한다(FR-KB-03).
 * <ul>
 *   <li>found가 false면 답과 근거 번호 없이 '근거 없음'으로 돌려준다.</li>
 *   <li>found가 true면 답이 있어야 하고, 근거 문서 번호가 1개 이상이며 모두 요청에 있던 번호여야 한다.
 *       LLM이 없는 문서 링크를 지어내지 못하게 하려는 규칙이다.</li>
 * </ul>
 * 틀리면 502 {@code AI_GENERATION_FAILED}다. 오류 메시지와 로그에는 AI가 쓴 내용을 남기지 않고 어떤 규칙에서 틀렸는지만 남긴다.
 */
@Component
public class KbAnswerResponseParser {

	private static final Logger log = LoggerFactory.getLogger(KbAnswerResponseParser.class);

	private static final int MAX_ANSWER_LENGTH = 3000;

	private final JsonMapper jsonMapper;

	public KbAnswerResponseParser(final JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	/**
	 * @param request 업무 모듈이 보낸 요청. 근거 문서 번호가 요청에 있던 것인지 확인하는 데 쓴다
	 * @param llmText LLM이 돌려준 글. JSON 앞뒤에 설명이나 코드블록 표시가 붙어 있어도 된다
	 * @throws CustomException 형식이나 규칙이 틀릴 때(502 AI_GENERATION_FAILED)
	 */
	public AiKbAnswerResult parse(final AiKbAnswerRequest request, final String llmText) {
		final JsonNode root = readRoot(llmText);
		if (!readFound(root.get("found"))) {
			return new AiKbAnswerResult(false, null, List.of());
		}
		final String answer = readAnswer(root.get("answer"));
		final List<Long> usedIds = readUsedDocumentIds(root.get("usedDocumentIds"));
		if (!documentIds(request).containsAll(usedIds)) {
			throw reject("요청에 없는 문서 번호");
		}
		return new AiKbAnswerResult(true, answer, usedIds);
	}

	/** 첫 '{'부터 마지막 '}'까지만 잘라 읽는다. 앞뒤 설명이나 ```json 표시는 버린다. */
	private JsonNode readRoot(final String llmText) {
		if (llmText == null || llmText.isBlank()) {
			throw reject("LLM 답이 비어 있음");
		}
		final int start = llmText.indexOf('{');
		final int end = llmText.lastIndexOf('}');
		if (start < 0 || end < start) {
			throw reject("JSON을 찾을 수 없음");
		}
		final JsonNode root;
		try {
			root = jsonMapper.readTree(llmText.substring(start, end + 1));
		} catch (JacksonException e) {
			throw reject("JSON 형식 오류");
		}
		if (root == null || !root.isObject()) {
			throw reject("JSON 객체가 아님");
		}
		return root;
	}

	/** true/false 또는 "true"/"false" 글자만 받는다. */
	private static boolean readFound(final JsonNode node) {
		if (node != null && node.isBoolean()) {
			return node.asBoolean();
		}
		if (node != null && node.isString()) {
			final String value = node.asString().trim();
			if ("true".equalsIgnoreCase(value)) {
				return true;
			}
			if ("false".equalsIgnoreCase(value)) {
				return false;
			}
		}
		throw reject("found 형식 오류");
	}

	private static String readAnswer(final JsonNode node) {
		if (node == null || !node.isString() || node.asString().isBlank()) {
			throw reject("답이 비어 있음");
		}
		final String answer = node.asString().strip();
		if (answer.length() > MAX_ANSWER_LENGTH) {
			throw reject("답이 너무 김");
		}
		return answer;
	}

	/** 중복은 하나로 합치고 처음 나온 순서를 지킨다. */
	private static List<Long> readUsedDocumentIds(final JsonNode node) {
		if (node == null || !node.isArray()) {
			throw reject("근거 문서 번호 형식 오류");
		}
		final Set<Long> ids = new LinkedHashSet<>();
		for (final JsonNode item : node) {
			ids.add(longValue(item));
		}
		if (ids.isEmpty()) {
			throw reject("근거 문서 번호가 없음");
		}
		return List.copyOf(ids);
	}

	/** 정수(12), 12.0, "12"를 받는다. 소수가 남는 값이나 숫자가 아닌 글은 형식 오류다. */
	private static Long longValue(final JsonNode node) {
		final BigDecimal value;
		if (node.isNumber()) {
			value = node.decimalValue();
		} else if (node.isString()) {
			try {
				value = new BigDecimal(node.asString().trim());
			} catch (NumberFormatException e) {
				throw reject("근거 문서 번호가 숫자가 아님");
			}
		} else {
			throw reject("근거 문서 번호 형식 오류");
		}
		try {
			return value.longValueExact();
		} catch (ArithmeticException e) {
			throw reject("근거 문서 번호가 정수가 아님");
		}
	}

	private static Set<Long> documentIds(final AiKbAnswerRequest request) {
		final Set<Long> ids = new HashSet<>();
		if (request != null && request.documents() != null) {
			for (final AiKbDocument document : request.documents()) {
				if (document != null && document.documentId() != null) {
					ids.add(document.documentId());
				}
			}
		}
		return ids;
	}

	private static CustomException reject(final String rule) {
		log.warn("AI 질문 응답 검증 실패: {}", rule);
		return new CustomException(ErrorCode.AI_GENERATION_FAILED);
	}
}