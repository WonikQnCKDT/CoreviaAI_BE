package org.wonik.coreviaai_be.domain.project.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;

public record ProjectFileResponse(
	Long id,
	String originalName,
	String contentType,
	long sizeBytes,
	Long uploaderId,
	Instant createdAt,
	Long folderId
) {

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
