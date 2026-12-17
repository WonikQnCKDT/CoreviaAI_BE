package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteLinkTargetType;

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
