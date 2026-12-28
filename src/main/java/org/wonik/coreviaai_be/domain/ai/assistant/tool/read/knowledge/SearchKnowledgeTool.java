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
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeEvidenceFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;

/**
 * 지식 허브에서 문서를 찾는다. 화면의 지식 허브처럼 두 종류를 함께 본다.
 * <ul>
 * <li>KB: 등록 신청 후 승인된 문서. 권한 확인은 기존 지식 허브 조회({@link KnowledgeEvidenceFinder})가 한다.</li>
 * <li>COMPANY_NOTE: 관리자가 직접 쓴 전사 공용 문서. 로그인한 사용자 모두 읽을 수 있다({@link KnowledgeHubCompanyNoteFinder}).</li>
 * </ul>
 * 의미 검색은 관련이 적어도 가까운 문서를 돌려주므로, 단어가 실제로 들어 있는 전사 공용 문서를 앞에 둔다.
 * 결과가 도구 길이 제한에 잘리지 않도록 두 종류를 합쳐 최대 {@value #LIMIT}건만 돌려준다.
 * 두 종류는 ID가 겹칠 수 있어 sourceType을 함께 보낸다. 모델은 이 값을 read_document에 그대로 쓴다.
 */
@Component
public class SearchKnowledgeTool {

	static final int LIMIT = 5;

	private final KnowledgeEvidenceFinder evidenceFinder;
	private final KnowledgeHubCompanyNoteFinder companyNoteFinder;
	private final AssistantTextMasker masker;

	public SearchKnowledgeTool(
		final KnowledgeEvidenceFinder evidenceFinder,
		final KnowledgeHubCompanyNoteFinder companyNoteFinder,
		final AssistantTextMasker masker
	) {
		this.evidenceFinder = evidenceFinder;
		this.companyNoteFinder = companyNoteFinder;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_KNOWLEDGE, description = """
		회사 지식 허브에서 문서를 검색합니다. 승인된 등록 문서(KB)와 관리자가 쓴 전사 공용 문서(COMPANY_NOTE)를 함께 찾습니다.
		본문을 읽을 때는 결과의 sourceType과 id를 read_document에 그대로 쓰세요.""")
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
		for (final VersionedNote found : companyNoteFinder.find(text)) {
			final Note note = found.note();
			collector.addSource(new AgentSource(
				AgentSourceType.COMPANY_NOTE,
				note.getId(),
				note.getTitle(),
				found.versionNo(),
				null));
			items.add(item(AgentSourceType.COMPANY_NOTE, note.getId(), note.getTitle(), note.getContent()));
		}
		for (final KnowledgeEvidence evidence : evidenceFinder.find(userId, text)) {
			if (items.size() == LIMIT) {
				break;
			}
			collector.addSource(new AgentSource(
				AgentSourceType.KB,
				evidence.registrationId(),
				evidence.title(),
				evidence.versionNo(),
				null));
			items.add(item(AgentSourceType.KB, evidence.registrationId(), evidence.title(), evidence.content()));
		}
		return ToolResponses.ok(items);
	}

	private Map<String, Object> item(final AgentSourceType type, final Long id, final String title, final String content) {
		final Map<String, Object> item = new LinkedHashMap<>();
		item.put("sourceType", type.name());
		item.put("id", id);
		item.put("title", masker.mask(title));
		item.put("excerpt", ToolResponses.excerpt(masker.mask(content)));
		return item;
	}
}
