package org.wonik.coreviaai_be.domain.project.service.result;

import org.wonik.coreviaai_be.domain.project.entity.FileFolder;

/** 파일 폴더 생성 결과. 멱등 재전송에 최초 응답을 저장하므로 엔티티를 담지 않는다. */
public record FileFolderResult(Long id, Long parentId, String name) {

	public static FileFolderResult from(final FileFolder folder) {
		return new FileFolderResult(folder.getId(), folder.getParentId(), folder.getName());
	}
}
