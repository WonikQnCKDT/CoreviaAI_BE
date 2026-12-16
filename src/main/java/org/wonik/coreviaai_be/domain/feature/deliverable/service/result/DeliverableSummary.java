package org.wonik.coreviaai_be.domain.feature.deliverable.service.result;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalStatus;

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
