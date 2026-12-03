package org.wonik.coreviaai_be.domain.project.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActionPermission;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

public interface ProjectActionPermissionRepository extends JpaRepository<ProjectActionPermission, Long> {

	List<ProjectActionPermission> findAllByProjectIdOrderById(Long projectId);

	Optional<ProjectActionPermission> findByProjectIdAndActorAndAction(Long projectId, ProjectActor actor, ProjectAction action);
}
