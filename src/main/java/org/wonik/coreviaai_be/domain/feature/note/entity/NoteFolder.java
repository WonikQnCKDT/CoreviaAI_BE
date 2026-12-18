package org.wonik.coreviaai_be.domain.feature.note.entity;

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

	@Column(name = "project_id", updatable = false)
	private Long projectId;

	@Column(name = "parent_id")
	private Long parentId;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Column(name = "is_default", nullable = false, updatable = false)
	private boolean defaultFolder;

	private NoteFolder(final Long userId, final Long projectId, final Long parentId, final String name, final int sortOrder,
		final boolean defaultFolder) {
		this.userId = userId;
		this.projectId = projectId;
		this.parentId = parentId;
		this.name = name;
		this.sortOrder = sortOrder;
		this.defaultFolder = defaultFolder;
	}

	public static NoteFolder of(final Long userId, final Long parentId, final String name, final int sortOrder,
		final boolean defaultFolder) {
		return new NoteFolder(userId, null, parentId, name, sortOrder, defaultFolder);
	}

	public static NoteFolder project(final Long createdBy, final Long projectId, final Long parentId,
		final String name, final int sortOrder, final boolean defaultFolder) {
		return new NoteFolder(createdBy, projectId, parentId, name, sortOrder, defaultFolder);
	}

	public void rename(final String newName) {
		this.name = newName;
	}

	/** 다른 부모 폴더 아래(또는 최상위, parentId가 null)로 옮기고 새 순서를 정한다. 순환 검사는 서비스가 한다. */
	public void moveTo(final Long newParentId, final int newSortOrder) {
		this.parentId = newParentId;
		this.sortOrder = newSortOrder;
	}
}
