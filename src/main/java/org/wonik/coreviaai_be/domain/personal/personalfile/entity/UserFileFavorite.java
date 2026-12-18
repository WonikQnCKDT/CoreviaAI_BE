package org.wonik.coreviaai_be.domain.personal.personalfile.entity;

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
 * 개인 파일 즐겨찾기(user_file_favorites, SCRUM-207). (file_id, user_id) 복합 FK라 DB도 본인 파일에만 걸 수 있게 막는다.
 * 행은 저장소의 멱등 INSERT로만 만든다.
 */
@Getter
@Entity
@Table(name = "user_file_favorites")
@IdClass(UserFileFavorite.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserFileFavorite {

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
