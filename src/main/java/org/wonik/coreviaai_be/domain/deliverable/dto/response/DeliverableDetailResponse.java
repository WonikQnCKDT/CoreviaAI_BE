package org.wonik.coreviaai_be.domain.deliverable.dto.response;

import java.time.Instant;
import java.util.List;

import org.wonik.coreviaai_be.domain.deliverable.entity.type.DeliverableApprovalStatus;
import org.wonik.coreviaai_be.domain.deliverable.service.result.DeliverableDetail;

public record DeliverableDetailResponse(
	Long id,
	Long projectId,
	Long phaseId,
	String title,
	String description,
	Long createdBy,
	Instant createdAt,
	Instant updatedAt,
	List<DeliverableVersionResponse> versions,
	DeliverableApprovalStatus latestRequestStatus,
	DeliverableApprovalResponse latestRequest
) {
	public static DeliverableDetailResponse from(final DeliverableDetail detail) {
		final var deliverable = detail.deliverable();
		final DeliverableApprovalResponse latest = detail.latestRequest() == null
			? null
			: DeliverableApprovalResponse.from(detail.latestRequest(), detail.histories());
		return new DeliverableDetailResponse(
			deliverable.getId(),
			deliverable.getProjectId(),
			deliverable.getPhaseId(),
			deliverable.getTitle(),
			deliverable.getDescription(),
			deliverable.getCreatedBy(),
			deliverable.getCreatedAt(),
			deliverable.getUpdatedAt(),
			detail.versions().stream().map(DeliverableVersionResponse::from).toList(),
			latest == null ? null : latest.status(),
			latest
		);
	}
}
