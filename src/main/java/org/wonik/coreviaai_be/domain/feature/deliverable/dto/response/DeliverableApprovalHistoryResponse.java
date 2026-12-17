package org.wonik.coreviaai_be.domain.feature.deliverable.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalHistory;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalAction;

public record DeliverableApprovalHistoryResponse(
	Long id,
	DeliverableApprovalAction action,
	String comment,
	Long actorUserId,
	Instant occurredAt
) {
	public static DeliverableApprovalHistoryResponse from(final DeliverableApprovalHistory history) {
		return new DeliverableApprovalHistoryResponse(
			history.getId(),
			history.getAction(),
			history.getComment(),
			history.getActorUserId(),
			history.getOccurredAt()
		);
	}
}
