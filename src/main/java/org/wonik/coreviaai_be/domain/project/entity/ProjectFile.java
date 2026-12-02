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

/**
 * 프로젝트 파일 메타데이터(FR-DOC-09). 내용은 FileStorage가 암호화해 저장하고, 이 행은 저장 키와 표시 정보만 가진다.
 */
@Getter
@Entity
@Table(name = "project_files")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectFile extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Column(name = "uploader_id", nullable = false, updatable = false)
	private Long uploaderId;

	@Column(name = "original_name", nullable = false, length = 255)
	private String originalName;

	@Column(name = "content_type", nullable = false, length = 100)
	private String contentType;

	@Column(name = "size_bytes", nullable = false)
	private long sizeBytes;

	@Column(name = "storage_key", nullable = false, length = 36, updatable = false)
	private String storageKey;

	private ProjectFile(
		final Long projectId,
		final Long uploaderId,
		final String originalName,
		final String contentType,
		final long sizeBytes,
		final String storageKey
	) {
		this.projectId = projectId;
		this.uploaderId = uploaderId;
		this.originalName = originalName;
		this.contentType = contentType;
		this.sizeBytes = sizeBytes;
		this.storageKey = storageKey;
	}

	public static ProjectFile of(
		final Long projectId,
		final Long uploaderId,
		final String originalName,
		final String contentType,
		final long sizeBytes,
		final String storageKey
	) {
		return new ProjectFile(projectId, uploaderId, originalName, contentType, sizeBytes, storageKey);
	}
}
