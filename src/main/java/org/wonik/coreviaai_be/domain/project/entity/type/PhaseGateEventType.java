package org.wonik.coreviaai_be.domain.project.entity.type;

/** 단계·게이트 이력 종류(FR-PRJ-05). 생성·지정 변경과 시작·완료, 게이트 판정을 구분한다. */
public enum PhaseGateEventType {
	APPROVER_ASSIGNED,
	APPROVER_CHANGED,
	PHASE_STARTED,
	PHASE_COMPLETED,
	GATE_PASSED,
	GATE_REJECTED
}
