package org.wonik.coreviaai_be.domain.assistant.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.LlmToolDefinition;
import org.wonik.coreviaai_be.domain.assistant.audit.AuditingToolCallback;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;
import org.wonik.global.audit.AuditActor;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 등록된 도구만 실행한다. 알 수 없는 이름이나 깨진 인자는 모델이 회복할 수 있는 JSON 오류로 돌려준다.
 */
@Component
public class DataToolRegistry {

	static final int MAX_ARGUMENT_CHARS = 8000;

	private final Map<String, AgentTool> tools;
	private final AuditingToolCallback auditing;
	private final JsonMapper jsonMapper;

	public DataToolRegistry(
		final List<AgentTool> tools,
		final AuditingToolCallback auditing,
		final JsonMapper jsonMapper
	) {
		final Map<String, AgentTool> indexed = new LinkedHashMap<>();
		for (final AgentTool tool : tools) {
			final String name = tool.definition().name();
			if (indexed.put(name, tool) != null) {
				throw new IllegalStateException("중복된 도구 이름: " + name);
			}
		}
		this.tools = Map.copyOf(indexed);
		this.auditing = auditing;
		this.jsonMapper = jsonMapper;
	}

	public List<LlmToolDefinition> definitions() {
		return tools.values().stream().map(AgentTool::definition).toList();
	}

	public String execute(final AuditActor actor, final ToolExecutionContext context, final String name, final String argumentsJson) {
		if (argumentsJson != null && argumentsJson.length() > MAX_ARGUMENT_CHARS) {
			return ToolResponses.error("ARGUMENTS_TOO_LARGE");
		}
		final AgentTool tool = tools.get(name);
		if (tool == null) {
			return ToolResponses.error("UNKNOWN_TOOL");
		}
		final JsonNode arguments;
		try {
			arguments = jsonMapper.readTree(argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson);
		} catch (JacksonException exception) {
			return ToolResponses.error("INVALID_ARGUMENTS");
		}
		if (!arguments.isObject()) {
			return ToolResponses.error("INVALID_ARGUMENTS");
		}
		return auditing.execute(actor, tool, context, arguments);
	}
}
