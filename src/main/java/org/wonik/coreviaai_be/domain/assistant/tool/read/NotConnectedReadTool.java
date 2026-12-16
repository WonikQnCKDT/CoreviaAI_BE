package org.wonik.coreviaai_be.domain.assistant.tool.read;

import java.util.List;
import java.util.Map;

import org.wonik.aiserver.llm.tool.LlmToolDefinition;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;
import org.wonik.coreviaai_be.domain.assistant.tool.AgentTool;
import org.wonik.coreviaai_be.domain.assistant.tool.ToolResponses;

import tools.jackson.databind.JsonNode;

/** 이름과 스키마만 등록하고, 조회 구현은 다음 이슈까지 연결하지 않는 읽기 도구. */
public abstract class NotConnectedReadTool implements AgentTool {

	private final LlmToolDefinition definition;

	protected NotConnectedReadTool(final String name, final String description) {
		this.definition = new LlmToolDefinition(name, description, Map.of(
			"type", "object",
			"properties", Map.of("query", Map.of(
				"type", "string",
				"description", "검색할 내용")),
			"required", List.of("query"),
			"additionalProperties", false));
	}

	@Override
	public LlmToolDefinition definition() {
		return definition;
	}

	@Override
	public String execute(final ToolExecutionContext context, final JsonNode arguments) {
		context.collector().markNotConnected();
		if (ToolResponses.text(arguments, "query") == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		return ToolResponses.notConnected();
	}
}
