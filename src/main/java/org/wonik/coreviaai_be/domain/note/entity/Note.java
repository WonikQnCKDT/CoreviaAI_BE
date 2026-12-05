package org.wonik.coreviaai_be.domain.note.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteOwnerType;
import org.wonik.global.common.entity.BaseTimeEntity;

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

/** 개인 노트(FR-PSN-05). 본문은 Markdown 텍스트이며 폴더가 없으면 최상위(수신함 밖)에 둔다. */
@Getter
@Entity
@Table(name = "notes")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Note extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;

	@Column(name = "folder_id")
	private Long folderId;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "content")
	private String content;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "owner_type", nullable = false, length = 20)
	private NoteOwnerType ownerType;

	private Note(final Long userId, final Long folderId, final String title, final String content,
		final NoteOwnerType ownerType) {
		this.userId = userId;
		this.folderId = folderId;
		this.title = title;
		this.content = content;
		this.ownerType = ownerType;
	}

	public static Note of(final Long userId, final Long folderId, final String title, final String content) {
		return new Note(userId, folderId, title, content, NoteOwnerType.PERSONAL);
	}

	/** 관리자가 쓰는 회사 노트. 폴더를 쓰지 않고, 공개 여부는 지식 허브에서 바로 정해진다. */
	public static Note company(final Long createdBy, final String title, final String content) {
		return new Note(createdBy, null, title, content, NoteOwnerType.COMPANY);
	}

	public boolean isPersonal() {
		return ownerType == NoteOwnerType.PERSONAL;
	}

	public void rename(final String newTitle) {
		this.title = newTitle;
	}

	public void changeContent(final String newContent) {
		this.content = newContent;
	}

	public void moveTo(final Long newFolderId) {
		this.folderId = newFolderId;
	}
}
