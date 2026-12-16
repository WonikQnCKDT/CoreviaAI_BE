package org.wonik.coreviaai_be.domain.feature.note.service.result;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;

/** 노트 생성 결과. 멱등 재전송에 최초 응답을 저장하므로 엔티티를 담지 않는다. */
public record NoteResult(
	Long id,
	Long folderId,
	String title,
	String content,
	Instant createdAt,
	Instant updatedAt,
	Set<NoteTag> tags,
	LocalDate calendarDate
) {

	public static NoteResult from(final Note note) {
		final Set<NoteTag> tags = note.getTags() == null ? Set.of() : Set.copyOf(note.getTags());
		return new NoteResult(note.getId(), note.getFolderId(), note.getTitle(), note.getContent(),
			note.getCreatedAt(), note.getUpdatedAt(), tags, note.getCalendarDate());
	}
}
