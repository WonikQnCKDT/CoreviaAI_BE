package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteView;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteResult;

/**
 * 노트 상세. readOnly가 true면 공유받은 사람이 보는 노트다. 이때 소유자의 폴더 ID는 내리지 않는다.
 */
public record NoteResponse(
	Long id,
	Long folderId,
	String title,
	String content,
	Instant createdAt,
	Instant updatedAt,
	boolean readOnly,
	Set<NoteTag> tags,
	LocalDate calendarDate
) {

	public static NoteResponse from(final Note note) {
		return new NoteResponse(note.getId(), note.getFolderId(), note.getTitle(), note.getContent(),
			 note.getCreatedAt(), note.getUpdatedAt(), false, note.getTags(), note.getCalendarDate());
	}

	public static NoteResponse from(final NoteResult result) {
		return new NoteResponse(result.id(), result.folderId(), result.title(), result.content(),
			result.createdAt(), result.updatedAt(), false, result.tags(), result.calendarDate());
	}

	public static NoteResponse from(final NoteView view) {
		final Note note = view.note();
		if (!view.readOnly()) {
			return from(note);
		}
		return new NoteResponse(note.getId(), null, note.getTitle(), note.getContent(),
				 note.getCreatedAt(), note.getUpdatedAt(), true, note.getTags(), note.getCalendarDate());
	}
}
