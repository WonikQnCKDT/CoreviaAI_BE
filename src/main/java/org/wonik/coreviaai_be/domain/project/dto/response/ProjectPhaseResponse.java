package org.wonik.coreviaai_be.domain.project.dto.response;

import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.entity.type.GateStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectPhaseResult;

/**
 * 단계 하나와 게이트 상태. 게이트 승인 액터가 미지정이면 gateApproverActor가 null이다.
 */
public record ProjectPhaseResponse(
	Long id,
	String name,
	int phaseOrder,
	int progress,
	PhaseStatus status,
	GateStatus gateStatus,
	ProjectActor gateApproverActor,
	LocalDate actualStartDate,
	LocalDate actualEndDate
) {

	public static ProjectPhaseResponse from(final ProjectPhaseResult result) {
		return new ProjectPhaseResponse(result.id(), result.name(), result.phaseOrder(), 0, result.status(),
			result.gateStatus(), result.gateApproverActor(), result.actualStartDate(), result.actualEndDate());
	}

	public static ProjectPhaseResponse of(final ProjectPhase phase, final int progress) {
		return new ProjectPhaseResponse(
			phase.getId(),
			phase.getName(),
			phase.getPhaseOrder(),
			progress,
			phase.getStatus(),
			phase.getGateStatus(),
			phase.getGateApproverActor(),
			phase.getActualStartDate(),
			phase.getActualEndDate()
		);
	}
}
