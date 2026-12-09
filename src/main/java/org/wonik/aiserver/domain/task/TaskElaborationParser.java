package org.wonik.aiserver.domain.task;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 업무 구체화 JSON만 읽는다. 형식이 아니면 502이고, 모델 문장은 고치지 않는다.
 * 오류 메시지에 원문을 붙이지 않는다.
 */
@Component
public class TaskElaborationParser {

	static final int TEXT_MAX = 2000;
	static final int QUESTIONS_JSON_MAX = 4000;

	private final JsonMapper jsonMapper;

	public TaskElaborationParser(final JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	public TaskElaborationContent parse(final String llmText) {
		final JsonNode root = readObject(llmText);
		final String goal = requiredText(root, "goal");
		final String deliverable = requiredText(root, "deliverable");
		final String completionConditions = requiredText(root, "completionConditions");
		final List<String> questions = questions(root.get("questions"));
		final String encoded = jsonMapper.writeValueAsString(questions);
		if (encoded.length() > QUESTIONS_JSON_MAX) {
			throw failed();
		}
		return new TaskElaborationContent(goal, deliverable, completionConditions, List.copyOf(questions));
	}

	private JsonNode readObject(final String llmText) {
		if (llmText == null) {
			throw failed();
		}
		final String trimmed = llmText.strip();
		if (!trimmed.startsWith("{")) {
			throw failed();
		}
		final JsonNode root;
		try {
			root = jsonMapper.readTree(trimmed);
		} catch (final JacksonException ex) {
			throw failed();
		}
		if (root == null || !root.isObject()) {
			throw failed();
		}
		return root;
	}

	private static String requiredText(final JsonNode root, final String field) {
		final JsonNode node = root.get(field);
		if (node == null || !node.isString()) {
			throw failed();
		}
		final String text = node.asString();
		if (text.length() > TEXT_MAX) {
			throw failed();
		}
		return text;
	}

	private static List<String> questions(final JsonNode node) {
		if (node == null || !node.isArray()) {
			throw failed();
		}
		final List<String> questions = new ArrayList<>();
		for (final JsonNode item : node) {
			if (item == null || !item.isString()) {
				throw failed();
			}
			final String text = item.asString();
			if (text.length() > TEXT_MAX) {
				throw failed();
			}
			questions.add(text);
		}
		return questions;
	}

	private static CustomException failed() {
		return new CustomException(ErrorCode.AI_GENERATION_FAILED);
	}
}
