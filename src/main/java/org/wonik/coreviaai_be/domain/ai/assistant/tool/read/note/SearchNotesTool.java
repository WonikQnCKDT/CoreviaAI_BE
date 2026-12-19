package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 질문자가 소유한 개인 노트만 document_chunks 의미 검색으로 찾는다.
 * 공유받은 노트와 프로젝트 노트는 이 도구에 포함하지 않는다.
 * 벡터 검색은 사용자 범위를 SQL에서 제한하지 않으므로, hit ID를 그대로 쓰지 않고
 * 현재 사용자 소유 개인 노트를 다시 읽은 뒤 읽기 권한을 한 번 더 확인한다.
 * 의미 검색이 꺼져 있거나 준비되지 않으면 키워드 검색으로 바꾸지 않고 AI_NOT_READY를 돌려준다.
 */
@Component
public class SearchNotesTool {

	/** 권한 확인에서 빠지는 후보가 있어도 결과를 채울 수 있게 넉넉히 받는다. 벡터 검색은 사용자 범위를 제한하지 않는다. */
	static final int CANDIDATES = 20;
	static final int LIMIT = 5;

	private final NoteRepository noteRepository;
	private final NoteAccessPolicy noteAccessPolicy;
	private final DocumentChunkIndex chunkIndex;
	private final AssistantTextMasker masker;

	public SearchNotesTool(
		final NoteRepository noteRepository,
		final NoteAccessPolicy noteAccessPolicy,
		final DocumentChunkIndex chunkIndex,
		final AssistantTextMasker masker
	) {
		this.noteRepository = noteRepository;
		this.noteAccessPolicy = noteAccessPolicy;
		this.chunkIndex = chunkIndex;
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
		if (!chunkIndex.isAvailable()) {
			return ToolResponses.error(ErrorCode.AI_NOT_READY.name());
		}
		final List<AiChunkHit> hits;
		try {
			final List<AiChunkHit> found = chunkIndex.search(text, Set.of(AiChunkSourceType.NOTE), CANDIDATES);
			hits = found == null ? List.of() : found;
		} catch (CustomException exception) {
			return ToolResponses.error(toolError(exception.getErrorCode()));
		}
		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		collector.markSearched();
		return ToolResponses.ok(readableOwnedNotes(userId, hits, collector));
	}

	private List<Map<String, Object>> readableOwnedNotes(
		final Long userId,
		final List<AiChunkHit> hits,
		final ToolCallCollector collector
	) {
		final Set<Long> candidateIds = new LinkedHashSet<>();
		if (hits != null) {
			for (final AiChunkHit hit : hits) {
				if (hit != null && hit.sourceType() == AiChunkSourceType.NOTE && hit.sourceId() != null) {
					candidateIds.add(hit.sourceId());
				}
			}
		}
		if (candidateIds.isEmpty()) {
			return List.of();
		}
		final Map<Long, Note> owned = new LinkedHashMap<>();
		for (final Note note : noteRepository.findOwnedPersonalByIds(userId, candidateIds)) {
			owned.put(note.getId(), note);
		}
		final List<Map<String, Object>> items = new ArrayList<>();
		final Set<Long> added = new LinkedHashSet<>();
		for (final AiChunkHit hit : hits) {
			if (items.size() == LIMIT) {
				break;
			}
			if (hit == null || hit.sourceType() != AiChunkSourceType.NOTE || hit.sourceId() == null) {
				continue;
			}
			if (!added.add(hit.sourceId())) {
				continue;
			}
			final Note note = owned.get(hit.sourceId());
			if (note == null || !userId.equals(note.getUserId()) || !noteAccessPolicy.canRead(note, userId)) {
				continue;
			}
			collector.addSource(new AgentSource(AgentSourceType.NOTE, note.getId(), note.getTitle(), null, null));
			final Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", note.getId());
			item.put("title", masker.mask(note.getTitle()));
			item.put("excerpt", ToolResponses.excerpt(masker.mask(note.getContent())));
			items.add(item);
		}
		return items;
	}

	private static String toolError(final ErrorCode errorCode) {
		if (errorCode == ErrorCode.AI_TIMEOUT) {
			return ErrorCode.AI_TIMEOUT.name();
		}
		if (errorCode == ErrorCode.AI_GENERATION_FAILED) {
			return ErrorCode.AI_GENERATION_FAILED.name();
		}
		return ErrorCode.AI_NOT_READY.name();
	}
}
