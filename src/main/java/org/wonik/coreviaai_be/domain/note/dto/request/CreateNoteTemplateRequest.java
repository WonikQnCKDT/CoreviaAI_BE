package org.wonik.coreviaai_be.domain.note.dto.request;

import org.wonik.coreviaai_be.domain.note.entity.type.NoteTemplateKind;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteTemplateScope;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateNoteTemplateRequest(
	@NotNull NoteTemplateScope scope,
	@Positive Long projectId,
	NoteTemplateKind kind,
	@Size(max = 100) String name,
	@Size(max = 50000) String content,
	@Positive Long sourceNoteId
) {
}
