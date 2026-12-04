package org.wonik.coreviaai_be.domain.project.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.project.entity.type.PhaseGateEventType;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.service.result.PhaseGateHistoryResult;

public record PhaseGateHistoryResponse(
	Long id,
	PhaseGateEventType eventType,
	ProjectActor approverActor,
	String decisionComment,
	Long decidedBy,
	String decidedByName,
	Instant occurredAt
) {

	public static PhaseGateHistoryResponse from(final PhaseGateHistoryResult result) {
		return new PhaseGateHistoryResponse(
			result.history().getId(),
			result.history().getEventType(),
			result.history().getApproverActor(),
			result.history().getDecisionComment(),
			result.history().getDecidedBy(),
			result.decidedByName(),
			result.history().getOccurredAt()
		);
	}
}
