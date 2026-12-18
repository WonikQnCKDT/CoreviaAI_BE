package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;

/**
 * 질문자가 소유한 개인 노트만 검색한다. 공유받은 노트와 프로젝트 노트는 이 도구에 포함하지 않는다.
 * 조회 후에도 읽기 권한을 한 번 더 확인한다.
 */
@Component
public class SearchNotesTool {

	static final int CANDIDATES = 8;
	static final int LIMIT = 5;

	private final NoteRepository noteRepository;
	private final NoteAccessPolicy noteAccessPolicy;
	private final AssistantTextMasker masker;

	public SearchNotesTool(
		final NoteRepository noteRepository,
		final NoteAccessPolicy noteAccessPolicy,
		final AssistantTextMasker masker
	) {
		this.noteRepository = noteRepository;
		this.noteAccessPolicy = noteAccessPolicy;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_NOTES, description = "현재 사용자가 소유한 개인 노트에서 검색합니다.")
	public String searchNotes(
		@ToolParam(description = "노트에서 검색할 내용") final String query,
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
		final List<Note> found = noteRepository.searchOwnedPersonal(
			userId, ToolResponses.likePattern(text), PageRequest.of(0, CANDIDATES));
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final Note note : found) {
			if (items.size() == LIMIT) {
				break;
			}
			if (!noteAccessPolicy.canRead(note, userId)) {
				continue;
			}
			collector.addSource(new AgentSource(AgentSourceType.NOTE, note.getId(), note.getTitle(), null, null));
			final Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", note.getId());
			item.put("title", masker.mask(note.getTitle()));
			item.put("excerpt", ToolResponses.excerpt(masker.mask(note.getContent())));
			items.add(item);
		}
		return ToolResponses.ok(items);
	}
}
