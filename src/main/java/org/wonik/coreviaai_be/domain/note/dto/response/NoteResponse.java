package org.wonik.coreviaai_be.domain.note.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.note.entity.Note;

public record NoteResponse(
	Long id,
	Long folderId,
	String title,
	String content,
	Instant createdAt,
	Instant updatedAt
) {

	public static NoteResponse from(final Note note) {
		return new NoteResponse(note.getId(), note.getFolderId(), note.getTitle(), note.getContent(),
			note.getCreatedAt(), note.getUpdatedAt());
	}
}
