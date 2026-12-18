package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import jakarta.validation.constraints.Size;

public record UpdateNoteTemplateRequest(
	@Size(max = 100) String name,
	@Size(max = 50000) String content
) {
}
