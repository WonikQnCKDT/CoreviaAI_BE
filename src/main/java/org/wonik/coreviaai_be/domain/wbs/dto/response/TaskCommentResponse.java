package org.wonik.coreviaai_be.domain.wbs.dto.response;

import java.time.Instant;
import java.util.List;

public record TaskCommentResponse(
	Long id,
	Long taskId,
	Long authorUserId,
	String authorName,
	String content,
	List<Long> mentionUserIds,
	Instant createdAt,
	Instant updatedAt
) {
}
