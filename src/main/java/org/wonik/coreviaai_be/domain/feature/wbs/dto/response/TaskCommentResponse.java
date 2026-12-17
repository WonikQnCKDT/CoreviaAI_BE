package org.wonik.coreviaai_be.domain.feature.wbs.dto.response;

import java.time.Instant;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.wbs.service.result.TaskCommentResult;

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

	public static TaskCommentResponse from(final TaskCommentResult result) {
		return new TaskCommentResponse(
			result.id(),
			result.taskId(),
			result.authorUserId(),
			result.authorName(),
			result.content(),
			result.mentionUserIds(),
			result.createdAt(),
			result.updatedAt()
		);
	}
}
