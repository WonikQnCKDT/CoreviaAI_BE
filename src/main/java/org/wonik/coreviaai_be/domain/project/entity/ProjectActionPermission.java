package org.wonik.coreviaai_be.domain.project.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 프로젝트의 액터별 행위 권한 한 칸(FR-PRJ-15). (프로젝트, 액터, 행위)마다 한 행이며, 행이 없으면 NONE으로 본다(기본 거부).
 */
@Getter
@Entity
@Table(name = "project_action_permissions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectActionPermission extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false)
	private Long projectId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "actor", nullable = false, length = 30)
	private ProjectActor actor;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "action_key", nullable = false, length = 50)
	private ProjectAction action;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "scope", nullable = false, length = 10)
	private ProjectPermissionScope scope;

	private ProjectActionPermission(
		final Long projectId,
		final ProjectActor actor,
		final ProjectAction action,
		final ProjectPermissionScope scope
	) {
		this.projectId = projectId;
		this.actor = actor;
		this.action = action;
		this.scope = scope;
	}

	public static ProjectActionPermission of(
		final Long projectId,
		final ProjectActor actor,
		final ProjectAction action,
		final ProjectPermissionScope scope
	) {
		return new ProjectActionPermission(projectId, actor, action, scope);
	}

	public void changeScope(final ProjectPermissionScope scope) {
		this.scope = scope;
	}
}
