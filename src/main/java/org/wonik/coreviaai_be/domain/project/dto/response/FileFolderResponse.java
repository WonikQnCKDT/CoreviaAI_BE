package org.wonik.coreviaai_be.domain.project.dto.response;

import org.wonik.coreviaai_be.domain.project.entity.FileFolder;

public record FileFolderResponse(Long id, Long parentId, String name) {

	public static FileFolderResponse from(final FileFolder folder) {
		return new FileFolderResponse(folder.getId(), folder.getParentId(), folder.getName());
	}
}
