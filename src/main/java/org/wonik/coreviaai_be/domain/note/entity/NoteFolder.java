package org.wonik.coreviaai_be.domain.note.entity;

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

/** 개인 노트 폴더(FR-PSN-05). 기본 폴더(수신함)는 삭제할 수 없다. */
@Getter
@Entity
@Table(name = "note_folders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NoteFolder extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;

	@Column(name = "parent_id")
	private Long parentId;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Column(name = "is_default", nullable = false, updatable = false)
	private boolean defaultFolder;

	private NoteFolder(final Long userId, final Long parentId, final String name, final int sortOrder,
		final boolean defaultFolder) {
		this.userId = userId;
		this.parentId = parentId;
		this.name = name;
		this.sortOrder = sortOrder;
		this.defaultFolder = defaultFolder;
	}

	public static NoteFolder of(final Long userId, final Long parentId, final String name, final int sortOrder,
		final boolean defaultFolder) {
		return new NoteFolder(userId, parentId, name, sortOrder, defaultFolder);
	}

	public void rename(final String newName) {
		this.name = newName;
	}
}
