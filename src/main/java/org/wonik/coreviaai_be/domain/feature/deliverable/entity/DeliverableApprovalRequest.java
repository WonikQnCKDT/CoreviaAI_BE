package org.wonik.coreviaai_be.domain.feature.deliverable.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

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

/** 산출물 한 버전에 대한 승인 요청. 대기 요청은 산출물당 하나다. */
@Getter
@Entity
@Table(name = "deliverable_approval_requests")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliverableApprovalRequest {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "deliverable_id", nullable = false, updatable = false)
	private Long deliverableId;

	@Column(name = "deliverable_version_id", nullable = false, updatable = false)
	private Long deliverableVersionId;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Column(name = "requester_user_id", nullable = false, updatable = false)
	private Long requesterUserId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "approver_actor", nullable = false, updatable = false, length = 30)
	private ProjectActor approverActor;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "status", nullable = false, length = 20)
	private DeliverableApprovalStatus status;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private DeliverableApprovalRequest(
		final Long deliverableId,
		final Long deliverableVersionId,
		final Long projectId,
		final Long requesterUserId,
		final ProjectActor approverActor,
		final Instant createdAt
	) {
		this.deliverableId = deliverableId;
		this.deliverableVersionId = deliverableVersionId;
		this.projectId = projectId;
		this.requesterUserId = requesterUserId;
		this.approverActor = approverActor;
		this.status = DeliverableApprovalStatus.PENDING;
		this.createdAt = createdAt;
	}

	public static DeliverableApprovalRequest pending(
		final Long deliverableId,
		final Long deliverableVersionId,
		final Long projectId,
		final Long requesterUserId,
		final ProjectActor approverActor,
		final Instant createdAt
	) {
		return new DeliverableApprovalRequest(
			deliverableId, deliverableVersionId, projectId, requesterUserId, approverActor, createdAt);
	}

	public void approve(final Instant resolvedAt) {
		resolve(DeliverableApprovalStatus.APPROVED, resolvedAt);
	}

	public void reject(final Instant resolvedAt) {
		resolve(DeliverableApprovalStatus.REJECTED, resolvedAt);
	}

	public void cancel(final Instant resolvedAt) {
		resolve(DeliverableApprovalStatus.CANCELLED, resolvedAt);
	}

	private void resolve(final DeliverableApprovalStatus next, final Instant resolvedAt) {
		if (this.status != DeliverableApprovalStatus.PENDING) {
			throw new CustomException(ErrorCode.INVALID_DELIVERABLE);
		}
		this.status = next;
		this.resolvedAt = resolvedAt;
	}
}
