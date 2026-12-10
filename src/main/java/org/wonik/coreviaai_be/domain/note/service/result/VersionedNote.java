package org.wonik.coreviaai_be.domain.note.service.result;

import org.wonik.coreviaai_be.domain.note.entity.Note;
import org.wonik.coreviaai_be.domain.note.entity.NoteVersion;

public record VersionedNote(Note note, Long versionId, Integer versionNo) {

	public static VersionedNote of(final Note note, final NoteVersion version) {
		return new VersionedNote(note, version.getId(), version.getVersionNo());
	}
}
