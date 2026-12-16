package org.wonik.coreviaai_be.domain.feature.deliverable.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableVersion;

public record DeliverableVersionResponse(
	Long id,
	int versionNo,
	String comment,
	Long fileId,
	Long createdBy,
	Instant createdAt
) {
	public static DeliverableVersionResponse from(final DeliverableVersion version) {
		return new DeliverableVersionResponse(
			version.getId(),
			version.getVersionNo(),
			version.getComment(),
			version.getFileId(),
			version.getCreatedBy(),
			version.getCreatedAt()
		);
	}
}
