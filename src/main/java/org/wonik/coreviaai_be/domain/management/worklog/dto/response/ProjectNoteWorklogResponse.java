package org.wonik.coreviaai_be.domain.management.worklog.dto.response;

import java.time.Instant;
import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.management.worklog.service.result.ProjectNoteWorklogResult;

public record ProjectNoteWorklogResponse(Long userId, LocalDate logDate, String content, Instant updatedAt) {

	public static ProjectNoteWorklogResponse from(final ProjectNoteWorklogResult result) {
		return new ProjectNoteWorklogResponse(result.userId(), result.logDate(), result.content(),
			result.updatedAt());
	}
}
