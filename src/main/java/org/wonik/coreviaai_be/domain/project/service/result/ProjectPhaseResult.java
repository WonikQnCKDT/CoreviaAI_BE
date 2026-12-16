package org.wonik.coreviaai_be.domain.project.service.result;

import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.entity.type.GateStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

/** 단계 상태 전이 결과. 멱등 재전송에 최초 응답을 저장하므로 엔티티를 담지 않는다. */
public record ProjectPhaseResult(
	Long id,
	String name,
	int phaseOrder,
	PhaseStatus status,
	GateStatus gateStatus,
	ProjectActor gateApproverActor,
	LocalDate actualStartDate,
	LocalDate actualEndDate
) {

	public static ProjectPhaseResult from(final ProjectPhase phase) {
		return new ProjectPhaseResult(phase.getId(), phase.getName(), phase.getPhaseOrder(), phase.getStatus(),
			phase.getGateStatus(), phase.getGateApproverActor(), phase.getActualStartDate(), phase.getActualEndDate());
	}
}
