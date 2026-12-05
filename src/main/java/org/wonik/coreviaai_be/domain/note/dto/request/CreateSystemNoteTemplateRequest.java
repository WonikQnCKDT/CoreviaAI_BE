package org.wonik.coreviaai_be.domain.note.dto.request;

import org.wonik.coreviaai_be.domain.note.entity.type.NoteTemplateKind;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateSystemNoteTemplateRequest(
	@NotNull NoteTemplateKind kind,
	@Size(min = 1, max = 100) String name,
	@Size(max = 50000) String content
) {
}
