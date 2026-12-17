package org.wonik.coreviaai_be.domain.personal.personalfile.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.personal.personalfile.entity.UserFile;

/** 개인 파일 응답. favorite은 본인이 즐겨찾기했는지다(SCRUM-207). 새로 만든 파일(업로드·복사)은 늘 false다. */
public record PersonalFileResponse(
	Long id,
	String originalName,
	String contentType,
	long sizeBytes,
	Long folderId,
	Instant createdAt,
	boolean favorite
) {

	public static PersonalFileResponse from(final UserFile file, final boolean favorite) {
		return new PersonalFileResponse(
			file.getId(),
			file.getOriginalName(),
			file.getContentType(),
			file.getSizeBytes(),
			file.getFolderId(),
			file.getCreatedAt(),
			favorite
		);
	}
}
