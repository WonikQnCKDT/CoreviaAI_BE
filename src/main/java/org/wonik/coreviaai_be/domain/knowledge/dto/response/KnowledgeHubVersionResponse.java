package org.wonik.coreviaai_be.domain.knowledge.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;

public record KnowledgeHubVersionResponse(
	Long versionId,
	int versionNo,
	String title,
	String content,
	Instant createdAt
) {

	public static KnowledgeHubVersionResponse from(final NoteVersion version) {
		return new KnowledgeHubVersionResponse(version.getId(), version.getVersionNo(), version.getTitle(),
			version.getContent(), version.getCreatedAt());
	}
}
