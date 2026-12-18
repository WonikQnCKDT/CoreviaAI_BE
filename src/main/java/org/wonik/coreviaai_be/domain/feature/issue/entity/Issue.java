package org.wonik.coreviaai_be.domain.feature.issue.entity;

import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueSeverity;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueType;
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

@Getter
@Entity
@Table(name = "issues")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Issue extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "issue_type", nullable = false, length = 20)
	private IssueType issueType;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private IssueSeverity severity;

	@Column(nullable = false, length = 200)
	private String title;

	@Column(length = 4000)
	private String description;

	@Column(name = "reproduce_steps", length = 4000)
	private String reproduceSteps;

	@Column(length = 500)
	private String environment;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private IssueStatus status;

	@Column(name = "assignee_user_id")
	private Long assigneeUserId;

	@Column(name = "reporter_user_id", nullable = false, updatable = false)
	private Long reporterUserId;

	@Column(name = "due_date")
	private LocalDate dueDate;

	@Column(name = "related_task_id")
	private Long relatedTaskId;

	@Column(name = "phase_id")
	private Long phaseId;

	@Column(name = "reopen_count", nullable = false)
	private int reopenCount;

	@Column(name = "closed_at")
	private Instant closedAt;

	@Version
	@Column(nullable = false)
	private long version;

	public static Issue register(
		final Long projectId,
		final IssueType issueType,
		final IssueSeverity severity,
		final String title,
		final String description,
		final String reproduceSteps,
		final String environment,
		final Long assigneeUserId,
		final Long reporterUserId,
		final LocalDate dueDate,
		final Long relatedTaskId,
		final Long phaseId
	) {
		final Issue issue = new Issue();
		issue.projectId = projectId;
		issue.issueType = issueType;
		issue.severity = severity;
		issue.title = title;
		issue.description = description;
		issue.reproduceSteps = reproduceSteps;
		issue.environment = environment;
		issue.status = IssueStatus.REGISTERED;
		issue.assigneeUserId = assigneeUserId;
		issue.reporterUserId = reporterUserId;
		issue.dueDate = dueDate;
		issue.relatedTaskId = relatedTaskId;
		issue.phaseId = phaseId;
		issue.reopenCount = 0;
		return issue;
	}

	public void changeDetails(
		final IssueType issueType,
		final IssueSeverity severity,
		final String title,
		final String description,
		final String reproduceSteps,
		final String environment,
		final Long assigneeUserId,
		final LocalDate dueDate,
		final Long relatedTaskId,
		final Long phaseId
	) {
		this.issueType = issueType;
		this.severity = severity;
		this.title = title;
		this.description = description;
		this.reproduceSteps = reproduceSteps;
		this.environment = environment;
		this.assigneeUserId = assigneeUserId;
		this.dueDate = dueDate;
		this.relatedTaskId = relatedTaskId;
		this.phaseId = phaseId;
	}

	public boolean isOwnedBy(final Long userId) {
		return reporterUserId.equals(userId) || (assigneeUserId != null && assigneeUserId.equals(userId));
	}

	public boolean isAssignedTo(final Long userId) {
		return assigneeUserId != null && assigneeUserId.equals(userId);
	}

	public void moveTo(final IssueStatus next, final Instant closedAt) {
		if (this.status == IssueStatus.CLOSED && next == IssueStatus.REOPENED) {
			reopenCount = reopenCount + 1;
			this.closedAt = null;
		} else if (next == IssueStatus.CLOSED) {
			this.closedAt = closedAt;
		}
		this.status = next;
	}
}
