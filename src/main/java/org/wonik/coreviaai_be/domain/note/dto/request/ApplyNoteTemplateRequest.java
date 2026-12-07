package org.wonik.coreviaai_be.domain.note.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ApplyNoteTemplateRequest(
	@Positive Long folderId,
	@Size(max = 200) String title,
	@Size(max = 50000) String content,
	@Valid NoteTemplateWorklogFields worklogFields
) {
}
