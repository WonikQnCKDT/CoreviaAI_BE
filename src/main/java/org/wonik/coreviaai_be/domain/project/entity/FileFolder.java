package org.wonik.coreviaai_be.domain.project.entity;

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

/** 프로젝트 파일 폴더(FR-DOC-09). 파일 이동의 대상이다. */
@Getter
@Entity
@Table(name = "file_folders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FileFolder extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Column(name = "parent_id")
	private Long parentId;

	@Column(nullable = false, length = 100)
	private String name;

	private FileFolder(final Long projectId, final Long parentId, final String name) {
		this.projectId = projectId;
		this.parentId = parentId;
		this.name = name;
	}

	public static FileFolder of(final Long projectId, final Long parentId, final String name) {
		return new FileFolder(projectId, parentId, name);
	}

	/** 이름 바꾸기(SCRUM-207). 이름 규칙은 호출자가 FileNameRules로 먼저 맞춘다. */
	public void rename(final String name) {
		this.name = name;
	}
}
