package org.wonik.coreviaai_be.domain.management.elaboration.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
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

/** 요청 시에만 만드는 업무 구체화 초안. 수락 전에는 업무를 바꾸지 않는다. */
@Getter
@Entity
@Table(name = "task_elaboration_drafts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TaskElaborationDraft {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Column(name = "task_id", nullable = false, updatable = false)
	private Long taskId;

	@Column(name = "requested_by", nullable = false, updatable = false)
	private Long requestedBy;

	@Column(nullable = false, length = 2000, updatable = false)
	private String goal;

	@Column(nullable = false, length = 2000, updatable = false)
	private String deliverable;

	@Column(name = "completion_conditions", nullable = false, length = 2000, updatable = false)
	private String completionConditions;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, updatable = false)
	private String questions;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private TaskElaborationStatus status;

	/** 수락할 때 AI 문장을 고쳤거나 일부 칸만 받아들였는지(NFR-11 수정률) */
	@Column(nullable = false)
	private boolean modified;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private TaskElaborationDraft(
		final Long projectId,
		final Long taskId,
		final Long requestedBy,
		final String goal,
		final String deliverable,
		final String completionConditions,
		final String questions,
		final Instant createdAt
	) {
		this.projectId = projectId;
		this.taskId = taskId;
		this.requestedBy = requestedBy;
		this.goal = goal;
		this.deliverable = deliverable;
		this.completionConditions = completionConditions;
		this.questions = questions;
		this.status = TaskElaborationStatus.DRAFT;
		this.createdAt = createdAt;
	}

	public static TaskElaborationDraft draft(
		final Long projectId,
		final Long taskId,
		final Long requestedBy,
		final String goal,
		final String deliverable,
		final String completionConditions,
		final String questions,
		final Instant createdAt
	) {
		return new TaskElaborationDraft(
			projectId, taskId, requestedBy, goal, deliverable, completionConditions, questions, createdAt);
	}

	/** 사람이 최종으로 받아들인 문장을 AI 초안과 견줘 수정 여부를 함께 남긴다. 받아들이지 않은 칸은 null이다. */
	public void accept(final String acceptedDescription, final String acceptedCompletionCriteria) {
		requireDraft();
		this.status = TaskElaborationStatus.ACCEPTED;
		this.modified = !sameText(proposedDescription(), acceptedDescription)
			|| !sameText(completionConditions, acceptedCompletionCriteria);
	}

	/** 화면이 업무 설명 칸에 제안하는 문장: 목표와 결과물을 줄바꿈으로 잇는다. */
	private String proposedDescription() {
		return goal.strip() + "\n" + deliverable.strip();
	}

	private static boolean sameText(final String proposed, final String accepted) {
		return proposed.strip().equals(accepted == null ? "" : accepted.replace("\r\n", "\n").strip());
	}

	public void reject() {
		requireDraft();
		this.status = TaskElaborationStatus.REJECTED;
	}

	private void requireDraft() {
		if (status != TaskElaborationStatus.DRAFT) {
			throw new CustomException(ErrorCode.TASK_ELABORATION_NOT_DRAFT);
		}
	}
}
