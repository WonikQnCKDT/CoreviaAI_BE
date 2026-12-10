package org.wonik.coreviaai_be.domain.note.dto.request;

import org.wonik.coreviaai_be.domain.note.entity.type.NoteLinkTargetType;

import jakarta.validation.constraints.NotNull;

public record SaveSelectionRequest(
	@NotNull NoteLinkTargetType sourceType,
	@NotNull Long sourceId,
	Long projectId,
	String selectedText,
	Long folderId,
	Long sourceVersionId,
	Boolean wholeDocument
) {
}
