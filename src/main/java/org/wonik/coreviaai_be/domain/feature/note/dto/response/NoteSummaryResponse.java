package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import java.time.Instant;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;

/** 노트 목록용 요약. 본문은 상세 조회에서만 준다. */
public record NoteSummaryResponse(
	Long id,
	Long folderId,
	String title,
	Instant updatedAt,
	Set<NoteTag> tags
) {

	public static NoteSummaryResponse from(final Note note) {
		return new NoteSummaryResponse(note.getId(), note.getFolderId(), note.getTitle(), note.getUpdatedAt(), note.getTags());
	}
}
