package org.wonik.coreviaai_be.domain.feature.issue.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;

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

/** 이슈 상태 이력. 추가만 한다. */
@Getter
@Entity
@Table(name = "issue_status_histories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IssueStatusHistory {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "issue_id", nullable = false, updatable = false)
	private Long issueId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "from_status", updatable = false, length = 20)
	private IssueStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "to_status", nullable = false, updatable = false, length = 20)
	private IssueStatus toStatus;

	@Column(updatable = false, length = 1000)
	private String comment;

	@Column(name = "changed_by", nullable = false, updatable = false)
	private Long changedBy;

	@Column(name = "occurred_at", nullable = false, updatable = false)
	private Instant occurredAt;

	public static IssueStatusHistory of(
		final Long issueId,
		final IssueStatus fromStatus,
		final IssueStatus toStatus,
		final String comment,
		final Long changedBy,
		final Instant occurredAt
	) {
		final IssueStatusHistory history = new IssueStatusHistory();
		history.issueId = issueId;
		history.fromStatus = fromStatus;
		history.toStatus = toStatus;
		history.comment = comment;
		history.changedBy = changedBy;
		history.occurredAt = occurredAt;
		return history;
	}
}
