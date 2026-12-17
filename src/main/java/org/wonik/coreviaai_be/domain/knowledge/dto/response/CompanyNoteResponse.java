package org.wonik.coreviaai_be.domain.knowledge.dto.response;

import java.time.Instant;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote;

public record CompanyNoteResponse(
	Long id, Long folderId, String title, String content, Instant createdAt, Instant updatedAt,
	boolean readOnly, Set<NoteTag> tags, Long versionId, Integer versionNo
) {

	public static CompanyNoteResponse from(final VersionedNote published, final boolean readOnly) {
		final Note note = published.note();
		return new CompanyNoteResponse(note.getId(), note.getFolderId(), note.getTitle(), note.getContent(),
			note.getCreatedAt(), note.getUpdatedAt(), readOnly, note.getTags(), published.versionId(), published.versionNo());
	}
}
