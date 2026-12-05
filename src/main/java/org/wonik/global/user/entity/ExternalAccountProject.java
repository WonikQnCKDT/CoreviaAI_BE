package org.wonik.global.user.entity;

import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A project explicitly granted to an external account (FR-ADM-11). */
@Getter
@Entity
@Table(name = "external_account_projects", uniqueConstraints =
	@UniqueConstraint(name = "uk_external_account_project", columnNames = {"user_id", "project_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalAccountProject extends BaseTimeEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "project_id", nullable = false)
	private Long projectId;

	private ExternalAccountProject(final Long userId, final Long projectId) {
		this.userId = userId;
		this.projectId = projectId;
	}

	public static ExternalAccountProject of(final Long userId, final Long projectId) {
		return new ExternalAccountProject(userId, projectId);
	}
}
