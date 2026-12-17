package org.wonik.coreviaai_be.domain.feature.deliverable.dto.response;

import java.time.Instant;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalStatus;
import org.wonik.coreviaai_be.domain.feature.deliverable.service.result.DeliverableDetail;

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
		final DeliverableDetail.Approval request = detail.latestRequest();
		final DeliverableApprovalResponse latest = request == null
			? null
			: new DeliverableApprovalResponse(
				request.id(),
				request.deliverableId(),
				request.deliverableVersionId(),
				request.projectId(),
				request.requesterUserId(),
				request.approverActor(),
				request.status(),
				request.resolvedAt(),
				request.createdAt(),
				request.histories().stream()
					.map(h -> new DeliverableApprovalHistoryResponse(h.id(), h.action(), h.comment(), h.actorUserId(),
						h.occurredAt()))
					.toList());
		return new DeliverableDetailResponse(
			detail.id(),
			detail.projectId(),
			detail.phaseId(),
			detail.title(),
			detail.description(),
			detail.createdBy(),
			detail.createdAt(),
			detail.updatedAt(),
			detail.versions().stream()
				.map(v -> new DeliverableVersionResponse(v.id(), v.versionNo(), v.comment(), v.fileId(), v.createdBy(),
					v.createdAt()))
				.toList(),
			latest == null ? null : latest.status(),
			latest
		);
	}
}
