package org.wonik.coreviaai_be.domain.project.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.project.service.result.ProjectFileResult;

/**
 * 프로젝트 파일 응답. favorite은 요청한 사람이 즐겨찾기했는지다(SCRUM-207). 새로 만든 파일(업로드·복사)은 늘 false다.
 */
public record ProjectFileResponse(
	Long id,
	String originalName,
	String contentType,
	long sizeBytes,
	Long uploaderId,
	Instant createdAt,
	Long folderId,
	boolean favorite
) {

	/** 새로 만든 파일. 아직 아무도 즐겨찾기하지 않았다. */
	public static ProjectFileResponse from(final ProjectFileResult result) {
		return from(result, false);
	}

	public static ProjectFileResponse from(final ProjectFileResult result, final boolean favorite) {
		return new ProjectFileResponse(result.id(), result.originalName(), result.contentType(), result.sizeBytes(),
			result.uploaderId(), result.createdAt(), result.folderId(), favorite);
	}
}
