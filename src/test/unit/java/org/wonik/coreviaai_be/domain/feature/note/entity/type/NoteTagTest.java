package org.wonik.coreviaai_be.domain.feature.note.entity.type;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NoteTagTest {

	@Test
	void systemTemplateKindsReceiveTheirMatchingFixedTag() {
		assertThat(NoteTag.forTemplateKind(NoteTemplateKind.WORKLOG)).containsExactly(NoteTag.WORKLOG);
		assertThat(NoteTag.forTemplateKind(NoteTemplateKind.MEETING)).containsExactly(NoteTag.MEETING);
		assertThat(NoteTag.forTemplateKind(NoteTemplateKind.WEEKLY_REPORT)).containsExactly(NoteTag.WEEKLY_REPORT);
	}

	@Test
	void customAndBlankTemplatesDoNotReceiveDefaultTags() {
		assertThat(NoteTag.forTemplateKind(NoteTemplateKind.CUSTOM)).isEmpty();
		assertThat(NoteTag.forTemplateKind(NoteTemplateKind.BLANK)).isEmpty();
	}
}
