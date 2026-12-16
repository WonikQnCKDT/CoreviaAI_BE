package org.wonik.coreviaai_be.domain.feature.note.service.result;

import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;

/** 노트 폴더 생성 결과. 멱등 재전송에 최초 응답을 저장하므로 엔티티를 담지 않는다. */
public record NoteFolderResult(Long id, Long parentId, String name, int sortOrder, boolean defaultFolder) {

	public static NoteFolderResult from(final NoteFolder folder) {
		return new NoteFolderResult(folder.getId(), folder.getParentId(), folder.getName(),
			folder.getSortOrder(), folder.isDefaultFolder());
	}
}
