package org.wonik.coreviaai_be.domain.assistant.tool.read.note;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.LlmToolDefinition;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;
import org.wonik.coreviaai_be.domain.assistant.tool.AgentTool;
import org.wonik.coreviaai_be.domain.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.assistant.tool.read.knowledge.SearchKnowledgeTool;
import org.wonik.coreviaai_be.domain.note.entity.Note;
import org.wonik.coreviaai_be.domain.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.note.service.NoteAccessPolicy;

import tools.jackson.databind.JsonNode;

/**
 * 질문자가 소유한 개인 노트만 검색한다. 공유받은 노트와 프로젝트 노트는 이 도구에 포함하지 않는다.
 * 조회 후에도 읽기 권한을 한 번 더 확인한다.
 */
@Component
public class SearchNotesTool implements AgentTool {

	static final int CANDIDATES = 8;
	static final int LIMIT = 5;

	private final NoteRepository noteRepository;
	private final NoteAccessPolicy noteAccessPolicy;

	public SearchNotesTool(final NoteRepository noteRepository, final NoteAccessPolicy noteAccessPolicy) {
		this.noteRepository = noteRepository;
		this.noteAccessPolicy = noteAccessPolicy;
	}

	@Override
	public LlmToolDefinition definition() {
		return new LlmToolDefinition(
			AgentToolNames.SEARCH_NOTES,
			"현재 사용자가 소유한 개인 노트에서 검색합니다.",
			SearchKnowledgeTool.querySchema("노트에서 검색할 내용"));
	}

	@Override
	public String execute(final ToolExecutionContext context, final JsonNode arguments) {
		final String query = ToolResponses.text(arguments, "query");
		if (query == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		context.collector().markSearched();
		final List<Note> found = noteRepository.searchOwnedPersonal(
			context.userId(), ToolResponses.likePattern(query), PageRequest.of(0, CANDIDATES));
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final Note note : found) {
			if (items.size() == LIMIT) {
				break;
			}
			if (!noteAccessPolicy.canRead(note, context.userId())) {
				continue;
			}
			context.collector().addSource(new AgentSource(
				AgentSourceType.NOTE, note.getId(), note.getTitle(), null, null));
			final Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", note.getId());
			item.put("title", note.getTitle());
			item.put("excerpt", ToolResponses.excerpt(note.getContent()));
			items.add(item);
		}
		return ToolResponses.ok(items);
	}
}
