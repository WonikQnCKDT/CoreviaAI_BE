package org.wonik.aiserver.domain.worklog.policy;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

@Component
public class WorklogSummaryResponseParser {

	private final ObjectReader reader;

	public WorklogSummaryResponseParser(final JsonMapper mapper) {
		reader = mapper.readerFor(JsonNode.class)
			.with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
			.with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
	}

	public WorklogSummaryResult parse(final String answer) {
		if (answer == null || answer.isBlank()) {
			throw invalidResponse();
		}
		final JsonNode root;
		try {
			root = reader.readValue(answer);
		} catch (final JacksonException ex) {
			// Parser diagnostics may contain sensitive fragments of the model response.
			throw invalidResponse();
		}
		if (root == null || !root.isObject()) {
			throw invalidResponse();
		}
		final List<String> warnings = new ArrayList<>();
		for (final JsonNode warning : array(root, "warnings")) {
			warnings.add(text(warning));
		}
		return new WorklogSummaryResult(items(root, "completed"), items(root, "inProgress"), items(root, "issues"),
			List.copyOf(warnings));
	}

	private static List<Item> items(final JsonNode root, final String field) {
		final List<Item> items = new ArrayList<>();
		for (final JsonNode item : array(root, field)) {
			if (!item.isObject()) {
				throw invalidResponse();
			}
			final List<Long> ids = new ArrayList<>();
			for (final JsonNode id : array(item, "sourceWorklogIds")) {
				if (!id.isIntegralNumber() || !id.canConvertToLong()) {
					throw invalidResponse();
				}
				ids.add(id.asLong());
			}
			items.add(new Item(text(item.get("text")), List.copyOf(ids)));
		}
		return List.copyOf(items);
	}

	private static JsonNode array(final JsonNode parent, final String field) {
		final JsonNode value = parent.get(field);
		if (value == null || !value.isArray()) {
			throw invalidResponse();
		}
		return value;
	}

	private static String text(final JsonNode node) {
		if (node == null || !node.isString()) {
			throw invalidResponse();
		}
		return node.asString();
	}

	private static CustomException invalidResponse() {
		return new CustomException(ErrorCode.AI_GENERATION_FAILED);
	}
}
