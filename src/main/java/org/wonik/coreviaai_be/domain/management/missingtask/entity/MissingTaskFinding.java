package org.wonik.coreviaai_be.domain.management.missingtask.entity;

import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

/** 하루·프로젝트 단위로 갈아 끼우는 누락 의심 한 건. 다른 날의 행은 지우지 않는다. */
@Getter
@Entity
@Table(name = "missing_task_findings")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MissingTaskFinding {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "reason", nullable = false, updatable = false, length = 40)
	private MissingTaskReason reason;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "target_type", nullable = false, updatable = false, length = 20)
	private MissingTaskTargetType targetType;

	@Column(name = "target_id", nullable = false, updatable = false)
	private Long targetId;

	@Column(name = "assignee_user_id", updatable = false)
	private Long assigneeUserId;

	@Column(name = "detected_on", nullable = false, updatable = false)
	private LocalDate detectedOn;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private MissingTaskFinding(
		final Long projectId,
		final MissingTaskReason reason,
		final MissingTaskTargetType targetType,
		final Long targetId,
		final Long assigneeUserId,
		final LocalDate detectedOn,
		final Instant createdAt
	) {
		this.projectId = projectId;
		this.reason = reason;
		this.targetType = targetType;
		this.targetId = targetId;
		this.assigneeUserId = assigneeUserId;
		this.detectedOn = detectedOn;
		this.createdAt = createdAt;
	}

	public static MissingTaskFinding of(
		final Long projectId,
		final MissingTaskReason reason,
		final MissingTaskTargetType targetType,
		final Long targetId,
		final Long assigneeUserId,
		final LocalDate detectedOn,
		final Instant createdAt
	) {
		return new MissingTaskFinding(projectId, reason, targetType, targetId, assigneeUserId, detectedOn, createdAt);
	}
}
