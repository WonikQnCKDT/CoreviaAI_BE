package org.wonik.coreviaai_be.domain.project.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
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
 * 멤버가 맡은 액터 한 개(FR-PRJ-04 복수 액터). 한 멤버는 여러 액터를 가질 수 있고(UNIQUE(project_member_id, actor)),
 * 허용 권한은 이 액터들의 합집합으로 본다. 대표 역할은 project_members.actor에 남긴다.
 */
@Getter
@Entity
@Table(name = "project_member_actors")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectMemberActor extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_member_id", nullable = false)
	private Long projectMemberId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "actor", nullable = false, length = 30)
	private ProjectActor actor;

	private ProjectMemberActor(final Long projectMemberId, final ProjectActor actor) {
		this.projectMemberId = projectMemberId;
		this.actor = actor;
	}

	public static ProjectMemberActor of(final Long projectMemberId, final ProjectActor actor) {
		return new ProjectMemberActor(projectMemberId, actor);
	}
}
