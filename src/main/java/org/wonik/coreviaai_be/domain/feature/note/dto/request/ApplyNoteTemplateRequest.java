package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ApplyNoteTemplateRequest(
	@NotNull(message = "요청 ID를 확인해 주세요") UUID requestId,
	@Positive Long folderId,
	@Size(max = 200) String title,
	@Size(max = 50000) String content,
	@Valid NoteTemplateWorklogFields worklogFields
) {
}
