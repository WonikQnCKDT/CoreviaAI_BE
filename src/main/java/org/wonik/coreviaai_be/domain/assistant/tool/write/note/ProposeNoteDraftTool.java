package org.wonik.coreviaai_be.domain.assistant.tool.write.note;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.LlmToolDefinition;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;
import org.wonik.coreviaai_be.domain.assistant.tool.AgentTool;
import org.wonik.coreviaai_be.domain.assistant.tool.ToolResponses;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 노트 저장을 제안만 한다. 노트를 만들지 않는다. 승인 후 저장은 챗봇의 승인 처리가 한다.
 * 폴더 ID가 있으면 승인 때 기존 노트 서비스가 질문자 소유인지 다시 확인한다.
 */
@Component
public class ProposeNoteDraftTool implements AgentTool {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Override
	public LlmToolDefinition definition() {
		final Map<String, Object> properties = new LinkedHashMap<>();
		properties.put("title", Map.of("type", "string", "description", "노트 제목"));
		properties.put("content", Map.of("type", "string", "description", "노트 본문"));
		properties.put("folderId", Map.of("type", "integer", "description", "저장할 개인 폴더 ID. 없으면 수신함"));
		return new LlmToolDefinition(
			AgentToolNames.PROPOSE_NOTE_DRAFT,
			"질문자의 개인 노트 저장을 제안합니다. 승인 전에는 저장하지 않습니다.",
			Map.of(
				"type", "object",
				"properties", properties,
				"required", List.of("title", "content"),
				"additionalProperties", false));
	}

	@Override
	public String execute(final ToolExecutionContext context, final JsonNode arguments) {
		final String title = text(arguments, "title", AgentPendingAction.MAX_TITLE_LENGTH);
		final String content = text(arguments, "content", AgentPendingAction.MAX_CONTENT_LENGTH);
		if (title == null || content == null) {
			return ToolResponses.error("INVALID_NOTE_DRAFT");
		}
		final Long folderId = longOrNull(arguments.get("folderId"));
		if (arguments.hasNonNull("folderId") && folderId == null) {
			return ToolResponses.error("INVALID_NOTE_DRAFT");
		}
		final AgentPendingAction action;
		try {
			action = AgentPendingAction.saveNote(title, content, folderId, null);
		} catch (IllegalArgumentException e) {
			return ToolResponses.error("INVALID_NOTE_DRAFT");
		}
		if (!context.collector().propose(action)) {
			return ToolResponses.error("PENDING_ACTION_EXISTS");
		}
		return JSON.writeValueAsString(Map.of("status", "PROPOSED", "title", action.title()));
	}

	private static String text(final JsonNode arguments, final String field, final int max) {
		final JsonNode node = arguments == null ? null : arguments.get(field);
		if (node == null || !node.isTextual()) {
			return null;
		}
		final String value = node.asString().strip();
		if (value.isEmpty() || value.length() > max) {
			return null;
		}
		return value;
	}

	private static Long longOrNull(final JsonNode node) {
		if (node == null || node.isNull()) {
			return null;
		}
		if (!node.isIntegralNumber()) {
			return null;
		}
		final long value = node.asLong();
		return value > 0 ? value : null;
	}
}
