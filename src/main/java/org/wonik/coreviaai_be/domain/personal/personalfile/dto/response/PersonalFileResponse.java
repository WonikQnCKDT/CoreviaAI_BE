package org.wonik.coreviaai_be.domain.personal.personalfile.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.personal.personalfile.entity.UserFile;

public record PersonalFileResponse(
	Long id,
	String originalName,
	String contentType,
	long sizeBytes,
	Long folderId,
	Instant createdAt
) {

	public static PersonalFileResponse from(final UserFile file) {
		return new PersonalFileResponse(
			file.getId(),
			file.getOriginalName(),
			file.getContentType(),
			file.getSizeBytes(),
			file.getFolderId(),
			file.getCreatedAt()
		);
	}
}
