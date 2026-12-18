package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateKind;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateScope;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateNoteTemplateRequest(
	@NotNull(message = "요청 ID를 확인해 주세요") UUID requestId,
	@NotNull NoteTemplateScope scope,
	@Positive Long projectId,
	NoteTemplateKind kind,
	@Size(max = 100) String name,
	@Size(max = 50000) String content,
	@Positive Long sourceNoteId
) {
}
