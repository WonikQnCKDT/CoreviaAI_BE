package org.wonik.coreviaai_be.domain.project.entity;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 프로젝트 파일 즐겨찾기(file_favorites, SCRUM-207). 사람마다 따로 갖는 표시다. 행은 저장소의 멱등 INSERT로만 만든다.
 * 권한은 API의 파일 조회 판정으로 막는다(DB는 파일·사용자 존재만 보장).
 */
@Getter
@Entity
@Table(name = "file_favorites")
@IdClass(FileFavorite.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FileFavorite {

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Id
	@Column(name = "file_id")
	private Long fileId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** 복합 키(user_id, file_id). */
	@EqualsAndHashCode
	@NoArgsConstructor(access = AccessLevel.PROTECTED)
	public static class Key implements Serializable {
		private Long userId;
		private Long fileId;
	}
}
