package org.wonik.coreviaai_be.domain.project.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectFileResult;

public record ProjectFileResponse(
	Long id,
	String originalName,
	String contentType,
	long sizeBytes,
	Long uploaderId,
	Instant createdAt,
	Long folderId
) {

	public static ProjectFileResponse from(final ProjectFileResult result) {
		return new ProjectFileResponse(result.id(), result.originalName(), result.contentType(), result.sizeBytes(),
			result.uploaderId(), result.createdAt(), result.folderId());
	}

	public static ProjectFileResponse from(final ProjectFile file) {
		return new ProjectFileResponse(
			file.getId(),
			file.getOriginalName(),
			file.getContentType(),
			file.getSizeBytes(),
			file.getUploadedBy(),
			file.getCreatedAt(),
			file.getFolderId()
		);
	}
}
