package org.wonik.coreviaai_be.domain.feature.note.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteLinkTargetType;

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

/** 노트와 업무·개인 일정·마일스톤의 연결(FR-PSN-05). 생성 후 바뀌지 않으며 연결 해제는 삭제로 한다. */
@Getter
@Entity
@Table(name = "note_links")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NoteLink {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "note_id", nullable = false, updatable = false)
	private Long noteId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "target_type", nullable = false, updatable = false, length = 30)
	private NoteLinkTargetType targetType;

	@Column(name = "target_id", nullable = false, updatable = false)
	private Long targetId;

	@Column(name = "source_title", length = 200, updatable = false)
	private String sourceTitle;

	@Column(name = "source_version_id", updatable = false)
	private Long sourceVersionId;

	@Column(name = "source_version_no", updatable = false)
	private Integer sourceVersionNo;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private NoteLink(final Long noteId, final NoteLinkTargetType targetType, final Long targetId,
		final String sourceTitle, final Long sourceVersionId, final Integer sourceVersionNo, final Instant createdAt) {
		this.noteId = noteId;
		this.targetType = targetType;
		this.targetId = targetId;
		this.sourceTitle = sourceTitle;
		this.sourceVersionId = sourceVersionId;
		this.sourceVersionNo = sourceVersionNo;
		this.createdAt = createdAt;
	}

	public static NoteLink of(final Long noteId, final NoteLinkTargetType targetType, final Long targetId,
		final Instant createdAt) {
		return new NoteLink(noteId, targetType, targetId, null, null, null, createdAt);
	}

	public static NoteLink knowledgeSource(final Long noteId, final Long sourceId, final String sourceTitle,
		final Long sourceVersionId, final Integer sourceVersionNo, final Instant createdAt) {
		return new NoteLink(noteId, NoteLinkTargetType.KNOWLEDGE, sourceId, sourceTitle, sourceVersionId,
			sourceVersionNo, createdAt);
	}
}
