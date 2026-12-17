package org.wonik.coreviaai_be.domain.feature.note.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType;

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
 * 노트 공유 한 건(FR-PSN-05). 읽기 권한만 준다. 프로젝트 공유는 읽을 때 현재 멤버 여부를 다시 확인하므로
 * 이 행은 권한 사본이 아니라 "누구에게 공유했는가"의 기록이다.
 */
@Getter
@Entity
@Table(name = "note_shares")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NoteShare {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "note_id", nullable = false, updatable = false)
	private Long noteId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "share_type", nullable = false, updatable = false, length = 20)
	private NoteShareType shareType;

	@Column(name = "target_id", nullable = false, updatable = false)
	private Long targetId;

	@Column(name = "shared_by_user_id", nullable = false, updatable = false)
	private Long sharedByUserId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private NoteShare(final Long noteId, final NoteShareType shareType, final Long targetId,
		final Long sharedByUserId, final Instant createdAt) {
		this.noteId = noteId;
		this.shareType = shareType;
		this.targetId = targetId;
		this.sharedByUserId = sharedByUserId;
		this.createdAt = createdAt;
	}

	public static NoteShare of(final Long noteId, final NoteShareType shareType, final Long targetId,
		final Long sharedByUserId, final Instant createdAt) {
		return new NoteShare(noteId, shareType, targetId, sharedByUserId, createdAt);
	}
}
