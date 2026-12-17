package org.wonik.coreviaai_be.domain.personal.personalfile.entity;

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

/** 개인 파일 폴더(user_file_folders, SCRUM-206). 소유자 본인의 파일만 담는다. */
@Getter
@Entity
@Table(name = "user_file_folders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserFileFolder extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "owner_user_id", nullable = false, updatable = false)
	private Long ownerUserId;

	@Column(name = "parent_id")
	private Long parentId;

	@Column(nullable = false, length = 100)
	private String name;

	private UserFileFolder(final Long ownerUserId, final Long parentId, final String name) {
		this.ownerUserId = ownerUserId;
		this.parentId = parentId;
		this.name = name;
	}

	public static UserFileFolder of(final Long ownerUserId, final Long parentId, final String name) {
		return new UserFileFolder(ownerUserId, parentId, name);
	}

	/** 이름 바꾸기(SCRUM-207). 이름 규칙은 호출자가 FileNameRules로 먼저 맞춘다. */
	public void rename(final String name) {
		this.name = name;
	}
}
