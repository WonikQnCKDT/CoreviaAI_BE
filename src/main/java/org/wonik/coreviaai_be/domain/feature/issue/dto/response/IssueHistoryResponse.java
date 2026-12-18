package org.wonik.coreviaai_be.domain.feature.issue.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.issue.entity.IssueStatusHistory;

public record IssueHistoryResponse(
	Long id,
	String fromStatus,
	String toStatus,
	String comment,
	Long changedBy,
	Instant occurredAt
) {
	public static IssueHistoryResponse from(final IssueStatusHistory history) {
		return new IssueHistoryResponse(
			history.getId(),
			history.getFromStatus() == null ? null : history.getFromStatus().name(),
			history.getToStatus().name(),
			history.getComment(),
			history.getChangedBy(),
			history.getOccurredAt()
		);
	}
}
