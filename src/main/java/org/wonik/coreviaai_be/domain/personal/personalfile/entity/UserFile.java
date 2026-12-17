package org.wonik.coreviaai_be.domain.personal.personalfile.entity;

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
 * 개인 파일 메타데이터(user_files, SCRUM-206). 소유자 본인만 다룬다. 내용은 FileStorage가 암호화해 저장하고,
 * 이 행은 저장 경로와 표시 정보만 가진다. 삭제는 deleted_at을 채우는 소프트 삭제다.
 */
@Getter
@Entity
@Table(name = "user_files")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserFile extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "owner_user_id", nullable = false, updatable = false)
	private Long ownerUserId;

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

	@Column(name = "deleted_at")
	private Instant deletedAt;

	private UserFile(
		final Long ownerUserId,
		final Long folderId,
		final String originalName,
		final String contentType,
		final long sizeBytes,
		final String filePath
	) {
		this.ownerUserId = ownerUserId;
		this.folderId = folderId;
		this.originalName = originalName;
		this.contentType = contentType;
		this.sizeBytes = sizeBytes;
		this.filePath = filePath;
	}

	public static UserFile of(
		final Long ownerUserId,
		final Long folderId,
		final String originalName,
		final String contentType,
		final long sizeBytes,
		final String filePath
	) {
		return new UserFile(ownerUserId, folderId, originalName, contentType, sizeBytes, filePath);
	}

	/** 소프트 삭제. 저장 파일은 그대로 둔다. */
	public void softDelete(final Instant now) {
		this.deletedAt = now;
	}

	/** 같은 소유자의 폴더로 옮긴다. null이면 폴더 밖이다. 소유자 확인은 호출자가 한다. */
	public void moveTo(final Long folderId) {
		this.folderId = folderId;
	}
}
