package org.wonik.coreviaai_be.domain.project.entity;

import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.project.entity.type.GateStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 프로젝트 단계와 게이트(FR-PRJ-01 ②·⑤, FR-PRJ-05). 단계 이름과 개수는 프로젝트별로 정한다.
 * 게이트 승인 액터를 저장한다. 기존 사용자 지정은 마이그레이션에서 해제한다. 단계 전환·게이트 판정과
 * 계획·실제 시작/종료일 관리는 FR-PRJ-05에서 다루고, WBS 작업(FR-WBS-01)은 이 단계를 최상위로 참조한다.
 */
@Getter
@Entity
@Table(name = "project_phases")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectPhase extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false)
	private Long projectId;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	/** 단계 순서(1부터). */
	@Column(name = "phase_order", nullable = false)
	private int phaseOrder;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "status", nullable = false, length = 20)
	private PhaseStatus status;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "gate_status", nullable = false, length = 20)
	private GateStatus gateStatus;

	@Column(name = "gate_approver_user_id")
	private Long gateApproverUserId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "gate_approver_actor", length = 30)
	private ProjectActor gateApproverActor;

	@Column(name = "actual_start_date")
	private LocalDate actualStartDate;

	@Column(name = "actual_end_date")
	private LocalDate actualEndDate;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	private ProjectPhase(
		final Long projectId,
		final String name,
		final int phaseOrder,
		final Long gateApproverUserId
	) {
		this.projectId = projectId;
		this.name = name;
		this.phaseOrder = phaseOrder;
		this.status = PhaseStatus.NOT_STARTED;
		this.gateStatus = GateStatus.PENDING;
		this.gateApproverUserId = gateApproverUserId;
	}

	public static ProjectPhase of(
		final Long projectId,
		final String name,
		final int phaseOrder,
		final Long gateApproverUserId
	) {
		return new ProjectPhase(projectId, name, phaseOrder, gateApproverUserId);
	}

	public void rename(final String newName) {
		this.name = newName;
	}

	public void reorder(final int newOrder) {
		this.phaseOrder = newOrder;
	}

	public void assignGateApprover(final Long gateApproverUserId) {
		this.gateApproverUserId = gateApproverUserId;
	}

	public void assignGateApproverActor(final ProjectActor actor) {
		this.gateApproverActor = actor;
		this.gateApproverUserId = null;
	}

	/** 단계 시작(FR-PRJ-05). 승인 없이 가능하며 호출자가 상태를 먼저 확인한다. */
	public void start(final LocalDate today) {
		this.status = PhaseStatus.IN_PROGRESS;
		this.actualStartDate = today;
	}

	/** 단계 완료(FR-PRJ-05). 게이트 판정은 완료 뒤에 한다. */
	public void complete(final LocalDate today) {
		this.status = PhaseStatus.COMPLETED;
		this.actualEndDate = today;
	}

	/** 게이트 판정 결과 기록(PASSED 또는 REJECTED). 호출자가 판정 권한과 자기 승인을 확인한다. */
	public void decideGate(final GateStatus result) {
		this.gateStatus = result;
	}
}
