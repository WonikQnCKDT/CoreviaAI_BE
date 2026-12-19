package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.data.domain.Pageable;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;

class SearchNotesToolTest {

	private final NoteRepository noteRepository = mock(NoteRepository.class);
	private final NoteAccessPolicy noteAccessPolicy = mock(NoteAccessPolicy.class);
	private final SearchNotesTool tool = new SearchNotesTool(noteRepository, noteAccessPolicy,
			new AssistantTextMasker(""));

	@Test
	@DisplayName("노트 제목과 발췌문을 자르기 전에 가린다")
	void masksNoteBeforeExcerpt() {
		final Note note = Note.of(4L, 1L, "담당 가상담당자", "가".repeat(390) + " sample@example.invalid");
		setId(note, 11L);
		when(noteRepository.searchOwnedPersonal(eq(4L), eq("%담당%"), any(Pageable.class))).thenReturn(List.of(note));
		when(noteAccessPolicy.canRead(note, 4L)).thenReturn(true);

		final String result = tool.searchNotes("담당", context(4L, new ToolCallCollector()));

		assertThat(result).contains("담당 ****", "가 ****").doesNotContain("가상담당자", "sample");
	}

	@Test
	@DisplayName("소유 노트 중 읽을 수 있는 것만 출처로 남긴다")
	void keepsReadableOwnedNotes() {
		final Note visible = Note.of(4L, 1L, "프로젝트 일정", "월요일 회의");
		setId(visible, 11L);
		final Note hidden = Note.of(4L, 1L, "비밀 일정", "숨김");
		setId(hidden, 12L);
		when(noteRepository.searchOwnedPersonal(eq(4L), eq("%일정%"), any(Pageable.class)))
			.thenReturn(List.of(visible, hidden));
		when(noteAccessPolicy.canRead(visible, 4L)).thenReturn(true);
		when(noteAccessPolicy.canRead(hidden, 4L)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchNotes("일정", context(4L, collector));

		assertThat(result).contains("프로젝트 일정").doesNotContain("비밀 일정");
		assertThat(collector.sources()).hasSize(1);
		assertThat(collector.sources().get(0).type()).isEqualTo(AgentSourceType.NOTE);
		assertThat(collector.sources().get(0).sourceId()).isEqualTo(11L);
		verify(noteRepository).searchOwnedPersonal(eq(4L), eq("%일정%"), any(Pageable.class));
	}

	@Test
	@DisplayName("와일드카드 문자는 검색어 그대로 이스케이프한다")
	void escapesLikeWildcards() {
		when(noteRepository.searchOwnedPersonal(eq(4L), eq("%10\\%%"), any(Pageable.class))).thenReturn(List.of());
		tool.searchNotes("10%", context(4L, new ToolCallCollector()));

		verify(noteRepository).searchOwnedPersonal(eq(4L), eq("%10\\%%"), any(Pageable.class));
	}

	private static ToolContext context(final Long userId, final ToolCallCollector collector) {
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
