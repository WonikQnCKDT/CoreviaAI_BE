package org.wonik.coreviaai_be.domain.feature.deliverable.dto.response;

import java.time.Instant;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalHistory;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalRequest;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalStatus;
import org.wonik.coreviaai_be.domain.feature.deliverable.service.result.DeliverableApprovalView;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

public record DeliverableApprovalResponse(
	Long id,
	Long deliverableId,
	Long deliverableVersionId,
	Long projectId,
	Long requesterUserId,
	ProjectActor approverActor,
	DeliverableApprovalStatus status,
	Instant resolvedAt,
	Instant createdAt,
	List<DeliverableApprovalHistoryResponse> histories
) {
	public static DeliverableApprovalResponse from(final DeliverableApprovalView view) {
		return from(view.request(), view.histories());
	}

	public static DeliverableApprovalResponse from(
		final DeliverableApprovalRequest request,
		final List<DeliverableApprovalHistory> histories
	) {
		return new DeliverableApprovalResponse(
			request.getId(),
			request.getDeliverableId(),
			request.getDeliverableVersionId(),
			request.getProjectId(),
			request.getRequesterUserId(),
			request.getApproverActor(),
			request.getStatus(),
			request.getResolvedAt(),
			request.getCreatedAt(),
			histories.stream().map(DeliverableApprovalHistoryResponse::from).toList()
		);
	}
}
