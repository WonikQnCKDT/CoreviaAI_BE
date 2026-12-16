package org.wonik.coreviaai_be.domain.project.service.result;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;

/** 프로젝트 파일 업로드 결과. 멱등 재전송에 최초 응답을 저장하므로 엔티티를 담지 않는다. */
public record ProjectFileResult(
	Long id,
	String originalName,
	String contentType,
	long sizeBytes,
	Long uploaderId,
	Instant createdAt,
	Long folderId
) {

	public static ProjectFileResult from(final ProjectFile file) {
		return new ProjectFileResult(file.getId(), file.getOriginalName(), file.getContentType(),
			file.getSizeBytes(), file.getUploadedBy(), file.getCreatedAt(), file.getFolderId());
	}
}
