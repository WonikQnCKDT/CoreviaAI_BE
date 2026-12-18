package org.wonik.coreviaai_be.domain.project.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActionPermission;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

public interface ProjectActionPermissionRepository extends JpaRepository<ProjectActionPermission, Long> {

	List<ProjectActionPermission> findAllByProjectIdOrderById(Long projectId);

	/** 여러 프로젝트의 한 행위 권한 행을 한 번에 읽는다(N+1 방지). */
	List<ProjectActionPermission> findAllByProjectIdInAndAction(Collection<Long> projectIds, ProjectAction action);

	Optional<ProjectActionPermission> findByProjectIdAndActorAndAction(Long projectId, ProjectActor actor, ProjectAction action);
}
