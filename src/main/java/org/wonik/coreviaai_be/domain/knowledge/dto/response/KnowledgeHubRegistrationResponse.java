package org.wonik.coreviaai_be.domain.knowledge.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;

public record KnowledgeHubRegistrationResponse(
	Long id,
	Long noteId,
	Long requesterUserId,
	KnowledgeRegistrationStatus status,
	Long approvedVersionId,
	boolean changedAfterApproval,
	String rejectReason,
	Long reviewedByUserId,
	Instant reviewedAt
) {

	public static KnowledgeHubRegistrationResponse from(final KnowledgeHubRegistration registration) {
		return new KnowledgeHubRegistrationResponse(registration.getId(), registration.getNoteId(),
			registration.getRequesterUserId(), registration.getStatus(), registration.getApprovedVersionId(),
			registration.isChangedAfterApproval(), registration.getRejectReason(),
			registration.getReviewedByUserId(), registration.getReviewedAt());
	}
}
