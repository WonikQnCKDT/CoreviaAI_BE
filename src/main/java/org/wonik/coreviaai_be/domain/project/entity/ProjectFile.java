package org.wonik.coreviaai_be.domain.project.entity;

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

/**
 * 파일 메타데이터(ERD files, FR-DOC-09). 내용은 FileStorage가 암호화해 저장하고, 이 행은 저장 경로와 표시 정보만 가진다.
 * 삭제는 deleted_at을 채우는 소프트 삭제다.
 */
@Getter
@Entity
@Table(name = "files")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectFile extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", updatable = false)
	private Long projectId;

	/** 폴더 기능(FR-DOC-09) 준비용. 지금은 항상 null이다. */
	@Column(name = "folder_id")
	private Long folderId;

	@Column(name = "original_name", nullable = false, length = 255)
	private String originalName;

	@Column(name = "file_path", nullable = false, length = 500, updatable = false)
	private String filePath;

	@Column(name = "content_type", nullable = false, length = 100)
	private String contentType;

	@Column(name = "size_bytes", nullable = false)
	private long sizeBytes;

	@Column(name = "uploaded_by", nullable = false, updatable = false)
	private Long uploadedBy;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	private ProjectFile(
		final Long projectId,
		final Long uploadedBy,
		final String originalName,
		final String contentType,
		final long sizeBytes,
		final String filePath
	) {
		this.projectId = projectId;
		this.uploadedBy = uploadedBy;
		this.originalName = originalName;
		this.contentType = contentType;
		this.sizeBytes = sizeBytes;
		this.filePath = filePath;
	}

	public static ProjectFile of(
		final Long projectId,
		final Long uploadedBy,
		final String originalName,
		final String contentType,
		final long sizeBytes,
		final String filePath
	) {
		return new ProjectFile(projectId, uploadedBy, originalName, contentType, sizeBytes, filePath);
	}

	/** 소프트 삭제. 저장 파일은 그대로 둔다. */
	public void softDelete(final Instant now) {
		this.deletedAt = now;
	}

	/** 같은 프로젝트 폴더로 옮긴다. null이면 폴더 밖이다. */
	public void moveTo(final Long folderId) {
		this.folderId = folderId;
	}
}
