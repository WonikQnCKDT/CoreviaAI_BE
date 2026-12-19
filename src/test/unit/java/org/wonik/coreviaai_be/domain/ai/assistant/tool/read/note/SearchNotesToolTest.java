package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class SearchNotesToolTest {

	private final NoteRepository noteRepository = mock(NoteRepository.class);
	private final NoteAccessPolicy noteAccessPolicy = mock(NoteAccessPolicy.class);
	private final DocumentChunkIndex chunkIndex = mock(DocumentChunkIndex.class);
	private final AssistantTextMasker masker = new AssistantTextMasker("");
	private final SearchNotesTool tool = new SearchNotesTool(noteRepository, noteAccessPolicy, chunkIndex, masker);

	@Test
	@DisplayName("노트 제목과 발췌문을 자르기 전에 가린다")
	void masksNoteBeforeExcerpt() {
		final Note note = Note.of(4L, 1L, "담당 가상담당자", "가".repeat(390) + " sample@example.invalid");
		setId(note, 11L);
		when(chunkIndex.isAvailable()).thenReturn(true);
		when(chunkIndex.search(eq("담당"), eq(Set.of(AiChunkSourceType.NOTE)), eq(SearchNotesTool.CANDIDATES)))
			.thenReturn(List.of(hit(AiChunkSourceType.NOTE, 11L, 0.9)));
		when(noteRepository.findOwnedPersonalByIds(eq(4L), anyCollection())).thenReturn(List.of(note));
		when(noteAccessPolicy.canRead(note, 4L)).thenReturn(true);

		final String result = tool.searchNotes("담당", context(4L, new ToolCallCollector()));

		assertThat(result).contains("담당 ****", "가 ****").doesNotContain("가상담당자", "sample");
	}

	@Test
	@DisplayName("의미 검색 점수 순서를 유지하고, 소유 개인 노트 중 읽을 수 있는 것만 출처로 남긴다")
	void keepsReadableOwnedNotesInScoreOrder() {
		final Note later = Note.of(4L, 1L, "나중 일정", "화요일 회의");
		setId(later, 12L);
		final Note first = Note.of(4L, 1L, "프로젝트 일정", "월요일 회의");
		setId(first, 11L);
		final Note hidden = Note.of(4L, 1L, "비밀 일정", "숨김");
		setId(hidden, 13L);
		when(chunkIndex.isAvailable()).thenReturn(true);
		when(chunkIndex.search(eq("일정"), eq(Set.of(AiChunkSourceType.NOTE)), eq(SearchNotesTool.CANDIDATES)))
			.thenReturn(List.of(
				hit(AiChunkSourceType.NOTE, 12L, 0.91),
				hit(AiChunkSourceType.KB, 99L, 0.88),
				hit(AiChunkSourceType.NOTE, 11L, 0.80),
				hit(AiChunkSourceType.NOTE, 13L, 0.70)));
		when(noteRepository.findOwnedPersonalByIds(eq(4L), anyCollection()))
			.thenReturn(List.of(first, hidden, later));
		when(noteAccessPolicy.canRead(first, 4L)).thenReturn(true);
		when(noteAccessPolicy.canRead(later, 4L)).thenReturn(true);
		when(noteAccessPolicy.canRead(hidden, 4L)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchNotes("일정", context(4L, collector));

		assertThat(result).contains("나중 일정").contains("프로젝트 일정").doesNotContain("비밀 일정");
		assertThat(result.indexOf("나중 일정")).isLessThan(result.indexOf("프로젝트 일정"));
		assertThat(collector.sources()).hasSize(2);
		assertThat(collector.sources().get(0).type()).isEqualTo(AgentSourceType.NOTE);
		assertThat(collector.sources().get(0).sourceId()).isEqualTo(12L);
		assertThat(collector.sources().get(1).sourceId()).isEqualTo(11L);
		assertThat(collector.searched()).isTrue();
		verify(noteRepository).findOwnedPersonalByIds(eq(4L), eq(Set.of(12L, 11L, 13L)));
		verify(noteAccessPolicy).canRead(later, 4L);
		verify(noteAccessPolicy).canRead(first, 4L);
		verify(noteAccessPolicy).canRead(hidden, 4L);
	}

	@Test
	@DisplayName("벡터 hit에 있어도 소유 개인 노트로 다시 읽히지 않으면 결과에 넣지 않는다")
	void dropsHitsOutsideOwnedPersonalNotes() {
		final Note owned = Note.of(4L, 1L, "내 일정", "본문");
		setId(owned, 11L);
		when(chunkIndex.isAvailable()).thenReturn(true);
		when(chunkIndex.search(eq("일정"), eq(Set.of(AiChunkSourceType.NOTE)), eq(SearchNotesTool.CANDIDATES)))
			.thenReturn(List.of(
				hit(AiChunkSourceType.NOTE, 21L, 0.95),
				hit(AiChunkSourceType.NOTE, 22L, 0.90),
				hit(AiChunkSourceType.NOTE, 11L, 0.70)));
		when(noteRepository.findOwnedPersonalByIds(eq(4L), anyCollection())).thenReturn(List.of(owned));
		when(noteAccessPolicy.canRead(owned, 4L)).thenReturn(true);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchNotes("일정", context(4L, collector));

		assertThat(result).contains("내 일정").doesNotContain("\"id\":21").doesNotContain("\"id\":22");
		assertThat(collector.sources()).extracting(source -> source.sourceId()).containsExactly(11L);
		verify(noteAccessPolicy).canRead(owned, 4L);
	}

	@Test
	@DisplayName("의미 검색이 꺼져 있으면 키워드 검색 없이 AI_NOT_READY를 돌려준다")
	void returnsNotReadyWhenRagDisabled() {
		when(chunkIndex.isAvailable()).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchNotes("일정", context(4L, collector));

		assertThat(result).contains("AI_NOT_READY");
		assertThat(collector.searched()).isFalse();
		assertThat(collector.sources()).isEmpty();
		verify(chunkIndex, never()).search(any(), anySet(), anyInt());
		verify(noteRepository, never()).findOwnedPersonalByIds(any(), anyCollection());
	}

	@Test
	@DisplayName("의미 검색이 실패하면 키워드 검색 없이 오류 코드를 돌려준다")
	void returnsSearchFailureWithoutKeywordFallback() {
		when(chunkIndex.isAvailable()).thenReturn(true);
		when(chunkIndex.search(eq("일정"), eq(Set.of(AiChunkSourceType.NOTE)), eq(SearchNotesTool.CANDIDATES)))
			.thenThrow(new CustomException(ErrorCode.AI_TIMEOUT));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchNotes("일정", context(4L, collector));

		assertThat(result).contains("AI_TIMEOUT");
		assertThat(collector.searched()).isFalse();
		verify(noteRepository, never()).findOwnedPersonalByIds(any(), anyCollection());
	}

	@Test
	@DisplayName("로그인하지 않았거나 검색어가 비거나 200자를 넘으면 검색하지 않는다")
	void rejectsUnauthorizedAndBlankQuery() {
		assertThat(tool.searchNotes("일정", context(null, new ToolCallCollector()))).contains("UNAUTHORIZED");
		assertThat(tool.searchNotes("  ", context(4L, new ToolCallCollector()))).contains("INVALID_QUERY");
		assertThat(tool.searchNotes("가".repeat(201), context(4L, new ToolCallCollector()))).contains("INVALID_QUERY");
		verify(chunkIndex, never()).isAvailable();
		verify(chunkIndex, never()).search(any(), anySet(), anyInt());
	}

	@Test
	@DisplayName("검색어 200자는 의미 검색을 수행한다")
	void acceptsMaxQueryLength() {
		when(chunkIndex.isAvailable()).thenReturn(true);
		when(chunkIndex.search(eq("가".repeat(200)), eq(Set.of(AiChunkSourceType.NOTE)), eq(SearchNotesTool.CANDIDATES)))
			.thenReturn(List.of());

		assertThat(tool.searchNotes("가".repeat(200), context(4L, new ToolCallCollector()))).contains("\"items\":[]");
	}

	@Test
	@DisplayName("의미 검색 결과가 없으면 빈 목록을 돌려주고 원본을 조회하지 않는다")
	void returnsEmptyWhenNoHits() {
		when(chunkIndex.isAvailable()).thenReturn(true);
		when(chunkIndex.search(eq("일정"), eq(Set.of(AiChunkSourceType.NOTE)), eq(SearchNotesTool.CANDIDATES)))
			.thenReturn(List.of());
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchNotes("일정", context(4L, collector));

		assertThat(result).contains("\"items\":[]");
		assertThat(collector.searched()).isTrue();
		verify(noteRepository, never()).findOwnedPersonalByIds(any(), anyCollection());
	}

	@Test
	@DisplayName("읽을 수 있는 소유 노트는 최대 다섯 건이다")
	void returnsAtMostFive() {
		when(chunkIndex.isAvailable()).thenReturn(true);
		final List<AiChunkHit> hits = new java.util.ArrayList<>();
		final List<Note> notes = new java.util.ArrayList<>();
		for (long id = 1; id <= 6; id++) {
			hits.add(hit(AiChunkSourceType.NOTE, id, 1.0 - id / 10.0));
			final Note note = Note.of(4L, 1L, "노트" + id, "본문" + id);
			setId(note, id);
			notes.add(note);
			when(noteAccessPolicy.canRead(note, 4L)).thenReturn(true);
		}
		when(chunkIndex.search(eq("노트"), eq(Set.of(AiChunkSourceType.NOTE)), eq(SearchNotesTool.CANDIDATES)))
			.thenReturn(hits);
		when(noteRepository.findOwnedPersonalByIds(eq(4L), anyCollection())).thenReturn(notes);

		final String result = tool.searchNotes("노트", context(4L, new ToolCallCollector()));

		assertThat(result).contains("노트1").contains("노트5").doesNotContain("노트6");
	}

	private static AiChunkHit hit(final AiChunkSourceType sourceType, final long sourceId, final double score) {
		return new AiChunkHit(sourceType, sourceId, score);
	}

	private static ToolContext context(final Long userId, final ToolCallCollector collector) {
		if (userId == null) {
			return new ToolContext(Map.of(ToolContextKeys.COLLECTOR, collector));
		}
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, userId,
			ToolContextKeys.COLLECTOR, collector));
	}

	private static void setId(final Note note, final Long id) {
		try {
			final var field = Note.class.getDeclaredField("id");
			field.setAccessible(true);
			field.set(note, id);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}
}
