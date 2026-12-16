package org.wonik.coreviaai_be.domain.assistant.tool;

import org.wonik.aiserver.llm.tool.LlmToolDefinition;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;

import tools.jackson.databind.JsonNode;

/** Agent에 등록하는 도구. execute는 모델에게 돌려줄 JSON 문자열을 만든다. */
public interface AgentTool {

	LlmToolDefinition definition();

	String execute(ToolExecutionContext context, JsonNode arguments);
}
