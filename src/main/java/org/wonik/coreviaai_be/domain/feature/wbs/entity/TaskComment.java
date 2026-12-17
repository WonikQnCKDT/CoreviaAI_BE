package org.wonik.coreviaai_be.domain.feature.wbs.entity;

import java.time.Instant;

import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 업무 코멘트(FR-TSK-06). 삭제는 deleted_at만 채운다. */
@Getter
@Entity
@Table(name = "task_comments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TaskComment extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "task_id", nullable = false, updatable = false)
	private Long taskId;

	@Column(name = "author_user_id", nullable = false, updatable = false)
	private Long authorUserId;

	@Column(nullable = false, length = 4000)
	private String content;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	public static TaskComment create(final Long taskId, final Long authorUserId, final String content) {
		final TaskComment comment = new TaskComment();
		comment.taskId = taskId;
		comment.authorUserId = authorUserId;
		comment.content = content;
		return comment;
	}

	public boolean isActive() {
		return deletedAt == null;
	}

	public boolean isWrittenBy(final Long userId) {
		return authorUserId.equals(userId);
	}

	public void rewrite(final String content) {
		this.content = content;
	}

	public void markDeleted(final Instant deletedAt) {
		this.deletedAt = deletedAt;
	}
}
