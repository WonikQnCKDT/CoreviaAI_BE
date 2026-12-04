package org.wonik.coreviaai_be.domain.note.dto.response;

import org.wonik.coreviaai_be.domain.note.entity.NoteFolder;

public record NoteFolderResponse(
	Long id,
	Long parentId,
	String name,
	int sortOrder,
	boolean defaultFolder
) {

	public static NoteFolderResponse from(final NoteFolder folder) {
		return new NoteFolderResponse(folder.getId(), folder.getParentId(), folder.getName(),
			folder.getSortOrder(), folder.isDefaultFolder());
	}
}
