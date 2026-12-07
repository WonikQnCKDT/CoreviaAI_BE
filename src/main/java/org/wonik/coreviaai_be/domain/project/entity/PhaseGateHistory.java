package org.wonik.coreviaai_be.domain.project.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseGateEventType;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 단계·게이트 이력(FR-PRJ-05). 추가만 하는 기록이라 컬럼은 updatable = false다.
 * 같은 단계의 가장 최근 PHASE_COMPLETED 행으로 완료한 사람을 알 수 있어 자기 승인을 막는 데 쓴다.
 */
@Getter
@Entity
@Table(name = "phase_gate_histories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PhaseGateHistory {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "phase_id", nullable = false, updatable = false)
	private Long phaseId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "event_type", nullable = false, updatable = false, length = 30)
	private PhaseGateEventType eventType;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "approver_actor", length = 30, updatable = false)
	private ProjectActor approverActor;

	@Column(name = "decision_comment", length = 1000, updatable = false)
	private String decisionComment;

	@Column(name = "decided_by", nullable = false, updatable = false)
	private Long decidedBy;

	@Column(name = "occurred_at", nullable = false, updatable = false)
	private Instant occurredAt;

	private PhaseGateHistory(
		final Long phaseId,
		final PhaseGateEventType eventType,
		final ProjectActor approverActor,
		final String decisionComment,
		final Long decidedBy,
		final Instant occurredAt
	) {
		this.phaseId = phaseId;
		this.eventType = eventType;
		this.approverActor = approverActor;
		this.decisionComment = decisionComment;
		this.decidedBy = decidedBy;
		this.occurredAt = occurredAt;
	}

	public static PhaseGateHistory of(
		final Long phaseId,
		final PhaseGateEventType eventType,
		final ProjectActor approverActor,
		final String decisionComment,
		final Long decidedBy,
		final Instant occurredAt
	) {
		return new PhaseGateHistory(phaseId, eventType, approverActor, decisionComment, decidedBy, occurredAt);
	}
}
