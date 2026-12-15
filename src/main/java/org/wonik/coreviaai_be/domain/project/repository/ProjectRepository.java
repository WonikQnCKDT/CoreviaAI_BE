package org.wonik.coreviaai_be.domain.project.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;

import jakarta.persistence.LockModeType;
import java.time.Instant;

public interface ProjectRepository extends JpaRepository<Project, Long> {

	boolean existsByCode(String code);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Project p where p.archivedAt is null and p.deletedAt is null and p.lastActivityAt <= :cutoff")
	List<Project> findAllByArchivedAtIsNullAndLastActivityAtLessThanEqual(@Param("cutoff") Instant cutoff);

	List<Project> findAllByArchivedAtLessThanEqual(Instant cutoff);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Project p where p.archivedAt <= :cutoff and p.status <> :excludedStatus order by p.id")
	List<Project> findPurgeableByArchivedAt(@Param("cutoff") Instant cutoff,
		@Param("excludedStatus") ProjectStatus excludedStatus);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Project p where p.archivedAt <= :cutoff and p.deleteNotifiedAt is null and p.status <> :excludedStatus")
	List<Project> findAllByArchivedAtLessThanEqualAndDeleteNotifiedAtIsNull(@Param("cutoff") Instant cutoff,
		@Param("excludedStatus") ProjectStatus excludedStatus);

	/** 시스템 관리자가 외부 계정 허용 범위를 구성할 때 사용할 프로젝트 식별자 목록이다. */
	@Query("select p from Project p where (:cursorId is null or p.id < :cursorId) order by p.id desc")
	List<Project> findPageForAdminOptions(@Param("cursorId") Long cursorId, Pageable pageable);

	/** 관리자 PM 재지정(FR-PRJ-04)은 프로젝트 코드로 대상을 찾는다. code는 대문자로 정규화된 값이어야 한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Project p where p.code = :code")
	Optional<Project> findByCodeForUpdate(@Param("code") String code);

	/**
	 * PM 구성을 바꾸는 작업(PM 추가·해제·제외·재지정)은 프로젝트 행을 잠그고 시작한다.
	 * 두 PM이 동시에 서로를 해제해 PM이 0명이 되는 일을 막기 위해서다(PM 최소 1명, FR-PRJ-04).
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Project p where p.id = :id")
	Optional<Project> findByIdForUpdate(@Param("id") Long id);

	/**
	 * 일반 사용자의 프로젝트 목록(커서 방식, id 내림차순 = 최신 생성순). null인 필터는 적용하지 않는다.
	 * 공개 범위(3.2 공통 규칙): 전사 공개, 주관 부서 중 하나가 내 부서인 부서 공개, 내가 멤버인 프로젝트만 보인다.
	 * 다른 정렬 기준은 커서 구성이 복잡해져 후속 이슈에서 다룬다. 호출자가 size + 1개를 요청한다.
	 */
	@Query("""
		select p from Project p
		where (:cursorId is null or p.id < :cursorId)
		  and (:status is null or p.status = :status)
		  and (:departmentId is null or exists (select d.id from ProjectDepartment d
		       where d.projectId = p.id and d.departmentId = :departmentId))
		  and (:pmUserId is null or exists (select pm.id from ProjectMember pm
		       where pm.projectId = p.id and pm.userId = :pmUserId
		         and pm.actor = org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor.PM))
		  and ((:archived = true and p.archivedAt is not null) or (:archived = false and p.archivedAt is null))
		  and p.deletedAt is null
		  and (p.visibility = org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility.COMPANY
		       or (p.visibility = org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility.DEPARTMENT
		           and :viewerDepartmentId is not null
		           and exists (select vd.id from ProjectDepartment vd
		                       where vd.projectId = p.id and vd.departmentId = :viewerDepartmentId))
		       or exists (select m.id from ProjectMember m where m.projectId = p.id and m.userId = :viewerId))
		order by p.id desc
		""")
	List<Project> findPageForUser(
		@Param("cursorId") Long cursorId,
		@Param("status") ProjectStatus status,
		@Param("departmentId") Long departmentId,
		@Param("pmUserId") Long pmUserId,
		@Param("viewerId") Long viewerId,
		@Param("viewerDepartmentId") Long viewerDepartmentId,
		@Param("archived") boolean archived,
		Pageable pageable
	);

	/**
	 * 경영진의 프로젝트 목록(커서 방식, id 내림차순). 주관 부서 중 하나라도 소속 범위(본인 부서와 모든 하위 부서)에 있는
	 * 프로젝트는 멤버 전용을 포함해 전부 보이고(3.1), 그 밖은 전사 공개만 보인다. scopeDepartmentIds는 비어 있지 않아야 한다.
	 */
	@Query("""
		select p from Project p
		where (:cursorId is null or p.id < :cursorId)
		  and (:status is null or p.status = :status)
		  and (:departmentId is null or exists (select d.id from ProjectDepartment d
		       where d.projectId = p.id and d.departmentId = :departmentId))
		  and (:pmUserId is null or exists (select pm.id from ProjectMember pm
		       where pm.projectId = p.id and pm.userId = :pmUserId
		         and pm.actor = org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor.PM))
		  and ((:archived = true and p.archivedAt is not null) or (:archived = false and p.archivedAt is null))
		  and p.deletedAt is null
		  and (exists (select sd.id from ProjectDepartment sd
		               where sd.projectId = p.id and sd.departmentId in :scopeDepartmentIds)
		       or p.visibility = org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility.COMPANY)
		order by p.id desc
		""")
	List<Project> findPageForExecutive(
		@Param("cursorId") Long cursorId,
		@Param("status") ProjectStatus status,
		@Param("departmentId") Long departmentId,
		@Param("pmUserId") Long pmUserId,
		@Param("scopeDepartmentIds") Collection<Long> scopeDepartmentIds,
		@Param("archived") boolean archived,
		Pageable pageable
	);

	@Query("""
		select p from Project p
		where (:cursorId is null or p.id < :cursorId)
		  and (:status is null or p.status = :status)
		  and (:departmentId is null or exists (select d.id from ProjectDepartment d
		       where d.projectId = p.id and d.departmentId = :departmentId))
		  and (:pmUserId is null or exists (select pm.id from ProjectMember pm
		       where pm.projectId = p.id and pm.userId = :pmUserId
		         and pm.actor = org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor.PM))
		  and ((:archived = true and p.archivedAt is not null) or (:archived = false and p.archivedAt is null))
		  and p.deletedAt is null
	  and exists (select e.id from ExternalAccountProject e
		       where e.projectId = p.id and e.userId = :viewerId)
		order by p.id desc
		""")
	List<Project> findPageForExternal(
		@Param("cursorId") Long cursorId,
		@Param("status") ProjectStatus status,
		@Param("departmentId") Long departmentId,
		@Param("pmUserId") Long pmUserId,
		@Param("viewerId") Long viewerId,
		@Param("archived") boolean archived,
		Pageable pageable
	);

	@Query("select p.id from Project p order by p.id")
	List<Long> findAllIds();

	/**
	 * 파일 메뉴(SCRUM-206)에 보일 프로젝트: 사용자가 멤버이고, 삭제·보관되지 않았고, 지정 기능이 켜진 프로젝트.
	 * 이름 오름차순, 같으면 id 오름차순.
	 */
	@Query("""
		select p from Project p
		where p.deletedAt is null
		  and p.archivedAt is null
		  and exists (select 1 from ProjectMember m where m.projectId = p.id and m.userId = :userId)
		  and exists (select 1 from ProjectFeatureAssignment f where f.projectId = p.id and f.feature = :feature)
		order by p.name asc, p.id asc
		""")
	List<Project> findMemberProjectsWithFeature(@Param("userId") Long userId, @Param("feature") ProjectFeature feature);
}
