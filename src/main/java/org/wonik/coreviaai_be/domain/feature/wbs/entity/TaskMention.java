package org.wonik.coreviaai_be.domain.feature.wbs.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 코멘트의 @멘션 대상. 알림 수신자와 같다. */
@Getter
@Entity
@Table(name = "task_mentions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TaskMention {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "comment_id", nullable = false, updatable = false)
	private Long commentId;

	@Column(name = "mentioned_user_id", nullable = false, updatable = false)
	private Long mentionedUserId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public static TaskMention of(final Long commentId, final Long mentionedUserId, final Instant createdAt) {
		final TaskMention mention = new TaskMention();
		mention.commentId = commentId;
		mention.mentionedUserId = mentionedUserId;
		mention.createdAt = createdAt;
		return mention;
	}
}
