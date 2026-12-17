package org.wonik.coreviaai_be.domain.feature.note.entity;

import java.util.LinkedHashSet;
import java.util.Set;
import java.time.LocalDate;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.note.crypto.NoteContentConverter;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType;
import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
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

	@Convert(converter = NoteContentConverter.class)
	@Column(name = "content")
	private String content;

	@Column(name = "calendar_date")
	private LocalDate calendarDate;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "note_tags", joinColumns = @JoinColumn(name = "note_id"))
	@Column(name = "tag_code", nullable = false, length = 30)
	@Enumerated(EnumType.STRING)
	@BatchSize(size = 50)
	private Set<NoteTag> tags = new LinkedHashSet<>();

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "owner_type", nullable = false, length = 20)
	private NoteOwnerType ownerType;

	private Note(final Long userId, final Long folderId, final String title, final String content,
		final NoteOwnerType ownerType, final Set<NoteTag> tags) {
		this.userId = userId;
		this.folderId = folderId;
		this.title = title;
		this.content = content;
		this.ownerType = ownerType;
		this.tags = new LinkedHashSet<>(tags);
	}

	public static Note of(final Long userId, final Long folderId, final String title, final String content) {
		return of(userId, folderId, title, content, Set.of());
	}

	public static Note of(final Long userId, final Long folderId, final String title, final String content,
		final Set<NoteTag> tags) {
		return new Note(userId, folderId, title, content, NoteOwnerType.PERSONAL, tags);
	}

	/** 관리자가 쓰는 회사 노트. 폴더를 쓰지 않고, 공개 여부는 지식 허브에서 바로 정해진다. */
	public static Note company(final Long createdBy, final String title, final String content) {
		return new Note(createdBy, null, title, content, NoteOwnerType.COMPANY, Set.of());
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

	public void setTags(final Set<NoteTag> newTags) {
		this.tags = new LinkedHashSet<>(newTags);
	}

	public void setCalendarDate(final LocalDate newCalendarDate) {
		this.calendarDate = newCalendarDate;
	}
}
