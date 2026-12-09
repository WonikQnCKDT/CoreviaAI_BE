package org.wonik.coreviaai_be.domain.deliverable.service.result;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.deliverable.entity.type.DeliverableApprovalStatus;

public record DeliverableSummary(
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
}
