package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteFolderResult;

public record NoteFolderResponse(
	Long id,
	Long parentId,
	String name,
	int sortOrder,
	boolean defaultFolder
) {

	public static NoteFolderResponse from(final NoteFolderResult result) {
		return new NoteFolderResponse(result.id(), result.parentId(), result.name(), result.sortOrder(),
			result.defaultFolder());
	}

	public static NoteFolderResponse from(final NoteFolder folder) {
		return new NoteFolderResponse(folder.getId(), folder.getParentId(), folder.getName(),
			folder.getSortOrder(), folder.isDefaultFolder());
	}
}
