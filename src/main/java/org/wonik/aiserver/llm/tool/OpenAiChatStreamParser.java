package org.wonik.aiserver.llm.tool;

import java.io.BufferedReader;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenAI 호환 SSE(data: JSON, 종료 data: [DONE])를 한 라운드 결과로 모은다.
 * 글자 조각은 listener로 넘기고, 도구 호출 조각은 index별로 이어 붙인다.
 */
public final class OpenAiChatStreamParser {

	private final JsonMapper jsonMapper;
	private final Clock clock;

	public OpenAiChatStreamParser(final JsonMapper jsonMapper, final Clock clock) {
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	public Parsed parse(
		final BufferedReader reader,
		final LlmDeltaListener listener,
		final Instant deadline
	) throws IOException {
		final StringBuilder text = new StringBuilder();
		final Map<Integer, ToolAccumulator> tools = new LinkedHashMap<>();
		String finishReason = "";
		JsonNode usage = null;
		String line;
		while ((line = reader.readLine()) != null) {
			if (deadline != null && !clock.instant().isBefore(deadline)) {
				throw new CustomException(ErrorCode.AI_TIMEOUT);
			}
			final String trimmed = line.trim();
			if (trimmed.isEmpty() || trimmed.startsWith(":")) {
				continue;
			}
			if (!trimmed.startsWith("data:")) {
				continue;
			}
			final String data = trimmed.substring("data:".length()).trim();
			if ("[DONE]".equals(data)) {
				break;
			}
			final JsonNode chunk;
			try {
				chunk = jsonMapper.readTree(data);
			} catch (JacksonException e) {
				throw new CustomException(ErrorCode.AI_GENERATION_FAILED, e);
			}
			if (chunk.path("usage").isObject()) {
				usage = chunk.path("usage");
			}
			final JsonNode choice = chunk.path("choices").path(0);
			if (choice.isMissingNode() || choice.isNull()) {
				continue;
			}
			final String reason = choice.path("finish_reason").asString("");
			if (!reason.isBlank() && !"null".equals(reason)) {
				finishReason = reason;
			}
			final JsonNode delta = choice.path("delta");
			appendText(text, delta.path("content"), listener);
			appendToolCalls(tools, delta.path("tool_calls"));
		}
		return new Parsed(text.toString(), toCalls(tools), finishReason, usage);
	}

	private static void appendText(final StringBuilder text, final JsonNode content, final LlmDeltaListener listener) {
		if (content.isMissingNode() || content.isNull() || !content.isValueNode()) {
			return;
		}
		final String piece = content.asString();
		if (piece == null || piece.isEmpty()) {
			return;
		}
		text.append(piece);
		if (listener != null) {
			try {
				listener.onText(piece);
			} catch (RuntimeException ignored) {
				// 화면 전송 실패가 생성 결과를 지우지 않는다.
			}
		}
	}

	private static void appendToolCalls(final Map<Integer, ToolAccumulator> tools, final JsonNode calls) {
		if (!calls.isArray()) {
			return;
		}
		for (final JsonNode call : calls) {
			final int index = call.path("index").isNumber() ? call.path("index").asInt() : tools.size();
			final ToolAccumulator accumulator = tools.computeIfAbsent(index, ignored -> new ToolAccumulator());
			final String id = call.path("id").asString("");
			if (!id.isBlank()) {
				accumulator.id = id;
			}
			final JsonNode function = call.path("function");
			final String name = function.path("name").asString("");
			if (!name.isBlank()) {
				accumulator.name = name;
			}
			final String arguments = function.path("arguments").asString("");
			if (!arguments.isEmpty()) {
				accumulator.arguments.append(arguments);
			}
		}
	}

	private static List<LlmToolCall> toCalls(final Map<Integer, ToolAccumulator> tools) {
		if (tools.isEmpty()) {
			return List.of();
		}
		final List<LlmToolCall> calls = new ArrayList<>();
		for (final Map.Entry<Integer, ToolAccumulator> entry : tools.entrySet()) {
			final ToolAccumulator accumulator = entry.getValue();
			if (accumulator.name == null || accumulator.name.isBlank()) {
				throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
			}
			final String id = accumulator.id == null || accumulator.id.isBlank()
				? "call-" + entry.getKey()
				: accumulator.id;
			calls.add(new LlmToolCall(id, accumulator.name, accumulator.arguments.toString()));
		}
		return List.copyOf(calls);
	}

	public record Parsed(String content, List<LlmToolCall> toolCalls, String finishReason, JsonNode usage) {
	}

	private static final class ToolAccumulator {
		private String id;
		private String name;
		private final StringBuilder arguments = new StringBuilder();
	}
}
