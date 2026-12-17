package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import java.time.Instant;
import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;

public record NoteCalendarItemResponse(Long id, String title, LocalDate calendarDate, Instant updatedAt) {

	public static NoteCalendarItemResponse from(final Note note) {
		return new NoteCalendarItemResponse(note.getId(), note.getTitle(), note.getCalendarDate(), note.getUpdatedAt());
	}
}
