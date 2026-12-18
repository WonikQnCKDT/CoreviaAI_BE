package org.wonik.coreviaai_be.domain.feature.wbs.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.DraftNote;

class WbsDraftContextReaderTest {

	private static final int LIMIT = 4_000;

	@Test
	@DisplayName("노트 본문이 제한 글자 수 이하이면 그대로 담고 잘리지 않았다고 표시한다")
	void keepsContentAtLimit() {
		final DraftNote note = WbsDraftContextReader.toDraftNote(Note.of(1L, null, "회의", "가".repeat(LIMIT)));
		assertThat(note.content()).hasSize(LIMIT);
		assertThat(note.truncated()).isFalse();
	}

	@Test
	@DisplayName("제한 글자 수를 넘는 노트는 잘라서 담고 truncated를 true로 표시한다")
	void truncatesContentOverLimit() {
		final DraftNote note = WbsDraftContextReader.toDraftNote(Note.of(1L, null, "회의", "가".repeat(LIMIT + 1)));
		assertThat(note.content()).hasSize(LIMIT);
		assertThat(note.truncated()).isTrue();
	}

	@Test
	@DisplayName("본문이 없는 노트는 빈 문자열로 담는다")
	void nullContentBecomesEmpty() {
		final DraftNote note = WbsDraftContextReader.toDraftNote(Note.of(1L, null, "회의", null));
		assertThat(note.content()).isEmpty();
		assertThat(note.truncated()).isFalse();
	}
}
