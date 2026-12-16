package org.wonik.coreviaai_be.domain.assistant.tool.read.knowledge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.LlmToolDefinition;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;
import org.wonik.coreviaai_be.domain.assistant.tool.AgentTool;
import org.wonik.coreviaai_be.domain.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.kb.service.KbEvidenceFinder;
import org.wonik.coreviaai_be.domain.kb.service.result.KbEvidence;

import tools.jackson.databind.JsonNode;

/** 질문자가 볼 수 있는 지식 허브 승인 문서만 찾는다. 권한 확인은 기존 지식 허브 조회가 한다. */
@Component
public class SearchKnowledgeTool implements AgentTool {

	private final KbEvidenceFinder evidenceFinder;

	public SearchKnowledgeTool(final KbEvidenceFinder evidenceFinder) {
		this.evidenceFinder = evidenceFinder;
	}

	@Override
	public LlmToolDefinition definition() {
		return new LlmToolDefinition(
			AgentToolNames.SEARCH_KNOWLEDGE,
			"질문자가 볼 수 있는 지식 허브 승인 문서에서 검색합니다.",
			querySchema("지식 허브에서 검색할 내용"));
	}

	@Override
	public String execute(final ToolExecutionContext context, final JsonNode arguments) {
		final String query = ToolResponses.text(arguments, "query");
		if (query == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		context.collector().markSearched();
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final KbEvidence evidence : evidenceFinder.find(context.userId(), query)) {
			context.collector().addSource(new AgentSource(
				AgentSourceType.KB,
				evidence.registrationId(),
				evidence.title(),
				evidence.versionNo(),
				null));
			final Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", evidence.registrationId());
			item.put("title", evidence.title());
			item.put("excerpt", ToolResponses.excerpt(evidence.content()));
			items.add(item);
		}
		return ToolResponses.ok(items);
	}

	public static Map<String, Object> querySchema(final String description) {
		return Map.of(
			"type", "object",
			"properties", Map.of("query", Map.of("type", "string", "description", description)),
			"required", List.of("query"),
			"additionalProperties", false);
	}
}
