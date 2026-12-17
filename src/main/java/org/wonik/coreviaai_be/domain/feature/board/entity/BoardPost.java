package org.wonik.coreviaai_be.domain.feature.board.entity;

import java.time.Instant;
import java.util.Objects;

import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 프로젝트 게시글(FR-DOC-04). 공지·자료를 고정할 수 있고, 삭제는 deleted_at을 채우는 소프트 삭제다.
 * 변경 이력 테이블은 두지 않는다.
 */
@Getter
@Entity
@Table(name = "board_posts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BoardPost extends BaseTimeEntity {

	public static final int TITLE_MAX_LENGTH = 200;
	public static final int BODY_MAX_LENGTH = 4_000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Column(nullable = false, length = TITLE_MAX_LENGTH)
	private String title;

	@Column(length = BODY_MAX_LENGTH)
	private String body;

	@Column(nullable = false)
	private boolean pinned;

	@Column(name = "author_user_id", nullable = false, updatable = false)
	private Long authorUserId;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Version
	@Column(nullable = false)
	private long version;

	public static BoardPost create(
		final Long projectId,
		final Long authorUserId,
		final String title,
		final String body,
		final boolean pinned
	) {
		final BoardPost post = new BoardPost();
		post.projectId = projectId;
		post.authorUserId = authorUserId;
		post.title = title;
		post.body = body;
		post.pinned = pinned;
		return post;
	}

	public boolean sameContent(final String title, final String body, final boolean pinned) {
		return this.title.equals(title) && Objects.equals(this.body, body) && this.pinned == pinned;
	}

	public void change(final String title, final String body, final boolean pinned) {
		this.title = title;
		this.body = body;
		this.pinned = pinned;
	}

	/** 소프트 삭제. 첨부 행은 남기고 목록·상세에서만 제외한다. */
	public void softDelete(final Instant now) {
		this.deletedAt = now;
	}
}
