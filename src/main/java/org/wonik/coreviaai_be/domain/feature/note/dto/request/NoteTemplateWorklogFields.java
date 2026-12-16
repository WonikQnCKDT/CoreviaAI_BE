package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** Values substituted into WORKLOG template placeholders. */
public record NoteTemplateWorklogFields(
	@Size(max = 200) String linkedTask,
	@Min(0) @Max(100) Integer progress,
	@Min(0) @Max(1440) Integer durationMinutes,
	Boolean completed
) {
}
