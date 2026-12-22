package org.wonik.coreviaai_be.domain.project.entity;

import java.time.LocalDate;
import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;
import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 프로젝트(FR-PRJ-01). 기간·공개 범위·운영 방식은 생성 후에도 PM이 바꿀 수 있다(FR-PRJ-14).
 * <p>
 * PM은 복수로 지정할 수 있어(FR-PRJ-04) 프로젝트 행이 아니라 PM 역할 멤버(project_members.actor = PM)로 관리한다.
 * createdBy는 최초 생성자 기록일 뿐 권한 판정에 쓰지 않는다. 주관 부서(0~N개)는 ProjectDepartment,
 * 기능 구성은 ProjectFeatureAssignment가 맡는다. 사용자·부서는 다른 모듈 소유라 JPA 연관관계 없이 ID만 가진다.
 * 기간은 달력 의미를 갖는 날짜라 LocalDate로 모델링하고, 생성 후 입력할 수 있어 비어 있을 수 있다.
 */
@Getter
@Entity
@Table(name = "projects")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Project extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "code", nullable = false, unique = true, length = 20)
	private String code;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Column(name = "start_date")
	private LocalDate startDate;

	@Column(name = "end_date")
	private LocalDate endDate;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "visibility", nullable = false, length = 20)
	private ProjectVisibility visibility;

	@Column(name = "template_id", nullable = false)
	private Long templateId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "methodology", nullable = false, length = 20)
	private Methodology methodology;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "department_type", nullable = false, length = 20)
	private DepartmentType departmentType;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "status", nullable = false, length = 20)
	private ProjectStatus status;

	@Column(name = "created_by", nullable = false)
	private Long createdBy;

	@Column(name = "last_activity_at")
	private Instant lastActivityAt;

	@Column(name = "inactive_notified_at")
	private Instant inactiveNotifiedAt;

	@Column(name = "archived_at")
	private Instant archivedAt;

	@Column(name = "delete_notified_at")
	private Instant deleteNotifiedAt;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	private Project(
		final String code,
		final String name,
		final LocalDate startDate,
		final LocalDate endDate,
		final ProjectVisibility visibility,
		final Long templateId,
		final Methodology methodology,
		final DepartmentType departmentType,
		final Long creatorUserId
	) {
		this.code = code;
		this.name = name;
		this.startDate = startDate;
		this.endDate = endDate;
		this.visibility = visibility;
		this.templateId = templateId;
		this.methodology = methodology;
		this.departmentType = departmentType;
		this.status = ProjectStatus.PLANNED;
		this.createdBy = creatorUserId;
	}

	/** 생성자를 PM 역할 멤버로 등록하는 일은 생성 서비스가 같은 트랜잭션에서 한다(요구사항 명세서 3.1). */
	public static Project create(
		final String code,
		final String name,
		final LocalDate startDate,
		final LocalDate endDate,
		final ProjectVisibility visibility,
		final Long templateId,
		final Methodology methodology,
		final DepartmentType departmentType,
		final Long creatorUserId
	) {
		return new Project(code, name, startDate, endDate, visibility, templateId, methodology, departmentType,
			creatorUserId);
	}

	public void changeBasicInfo(final LocalDate startDate, final LocalDate endDate, final ProjectVisibility visibility) {
		this.startDate = startDate;
		this.endDate = endDate;
		this.visibility = visibility;
	}

	public void changeMethodology(final Methodology methodology) {
		this.methodology = methodology;
	}

	public void recordActivity(final Instant at) {
		if (archivedAt == null && at != null) {
			if (lastActivityAt == null || at.isAfter(lastActivityAt)) {
				lastActivityAt = at;
			}
			inactiveNotifiedAt = null;
		}
	}

	public void markInactiveNotified(final Instant at) {
		if (archivedAt == null && inactiveNotifiedAt == null) {
			inactiveNotifiedAt = at;
		}
	}

	public void archive(final Instant at) {
		if (archivedAt == null) {
			archivedAt = at;
		}
	}

	public void restore(final Instant at) {
		archivedAt = null;
		deleteNotifiedAt = null;
		lastActivityAt = at;
		inactiveNotifiedAt = null;
	}

	/** PM이 프로젝트를 완료로 표시한다(SCRUM-133). 이미 완료면 바꾸지 않고 false. */
	public boolean complete() {
		if (status == ProjectStatus.COMPLETED) {
			return false;
		}
		status = ProjectStatus.COMPLETED;
		return true;
	}

	/** 완료한 프로젝트를 다시 진행 중으로 되돌린다(SCRUM-133). 완료 상태가 아니면 바꾸지 않고 false. */
	public boolean reopen() {
		if (status != ProjectStatus.COMPLETED) {
			return false;
		}
		status = ProjectStatus.IN_PROGRESS;
		return true;
	}

	/** PM이 삭제한 프로젝트 표시(FR-PRJ-18 소프트 삭제). 목록·상세 조회에서 숨긴다. */
	public void markDeleted(final Instant at) {
		if (deletedAt == null) {
			deletedAt = at;
		}
	}

	public void markDeleteNotified(final Instant at) {
		if (archivedAt != null && deleteNotifiedAt == null) {
			deleteNotifiedAt = at;
		}
	}
}
