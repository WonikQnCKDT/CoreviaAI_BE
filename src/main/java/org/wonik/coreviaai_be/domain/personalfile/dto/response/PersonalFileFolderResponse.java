package org.wonik.coreviaai_be.domain.personalfile.dto.response;

import org.wonik.coreviaai_be.domain.personalfile.entity.UserFileFolder;

public record PersonalFileFolderResponse(Long id, String name, Long parentId) {

	public static PersonalFileFolderResponse from(final UserFileFolder folder) {
		return new PersonalFileFolderResponse(folder.getId(), folder.getName(), folder.getParentId());
	}
}
