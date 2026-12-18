package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.knowledge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeEvidenceFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;

/** 질문자가 볼 수 있는 지식 허브 승인 문서만 찾는다. 권한 확인은 기존 지식 허브 조회가 한다. */
@Component
public class SearchKnowledgeTool {

	private final KnowledgeEvidenceFinder evidenceFinder;
	private final AssistantTextMasker masker;

	public SearchKnowledgeTool(
		final KnowledgeEvidenceFinder evidenceFinder,
		final AssistantTextMasker masker
	) {
		this.evidenceFinder = evidenceFinder;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_KNOWLEDGE, description = "질문자가 볼 수 있는 지식 허브 승인 문서에서 검색합니다.")
	public String searchKnowledge(
		@ToolParam(description = "지식 허브에서 검색할 내용") final String query,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final String text = ToolResponses.text(query);
		if (text == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		collector.markSearched();
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final KnowledgeEvidence evidence : evidenceFinder.find(userId, text)) {
			collector.addSource(new AgentSource(
				AgentSourceType.KB,
				evidence.registrationId(),
				evidence.title(),
				evidence.versionNo(),
				null));
			final Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", evidence.registrationId());
			item.put("title", masker.mask(evidence.title()));
			item.put("excerpt", ToolResponses.excerpt(masker.mask(evidence.content())));
			items.add(item);
		}
		return ToolResponses.ok(items);
	}
}
