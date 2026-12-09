package org.wonik.coreviaai_be.domain.deliverable.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.deliverable.entity.type.DeliverableApprovalStatus;
import org.wonik.coreviaai_be.domain.deliverable.service.result.DeliverableSummary;

public record DeliverableSummaryResponse(
	Long id,
	Long projectId,
	Long phaseId,
	String title,
	String description,
	int latestVersionNo,
	DeliverableApprovalStatus latestRequestStatus,
	Instant createdAt,
	Instant updatedAt
) {
	public static DeliverableSummaryResponse from(final DeliverableSummary summary) {
		return new DeliverableSummaryResponse(
			summary.id(),
			summary.projectId(),
			summary.phaseId(),
			summary.title(),
			summary.description(),
			summary.latestVersionNo(),
			summary.latestRequestStatus(),
			summary.createdAt(),
			summary.updatedAt()
		);
	}
}
