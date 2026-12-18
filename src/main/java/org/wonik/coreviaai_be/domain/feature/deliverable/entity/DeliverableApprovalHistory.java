package org.wonik.coreviaai_be.domain.feature.deliverable.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalAction;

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

/** 승인·반려·취소 이력. 추가만 한다. */
@Getter
@Entity
@Table(name = "deliverable_approval_histories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliverableApprovalHistory {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "request_id", nullable = false, updatable = false)
	private Long requestId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "action", nullable = false, updatable = false, length = 20)
	private DeliverableApprovalAction action;

	@Column(name = "comment", length = 2000, updatable = false)
	private String comment;

	@Column(name = "actor_user_id", nullable = false, updatable = false)
	private Long actorUserId;

	@Column(name = "occurred_at", nullable = false, updatable = false)
	private Instant occurredAt;

	private DeliverableApprovalHistory(
		final Long requestId,
		final DeliverableApprovalAction action,
		final String comment,
		final Long actorUserId,
		final Instant occurredAt
	) {
		this.requestId = requestId;
		this.action = action;
		this.comment = comment;
		this.actorUserId = actorUserId;
		this.occurredAt = occurredAt;
	}

	public static DeliverableApprovalHistory of(
		final Long requestId,
		final DeliverableApprovalAction action,
		final String comment,
		final Long actorUserId,
		final Instant occurredAt
	) {
		return new DeliverableApprovalHistory(requestId, action, comment, actorUserId, occurredAt);
	}
}
