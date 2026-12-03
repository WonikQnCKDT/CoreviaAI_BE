package org.wonik.coreviaai_be.domain.project.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMemberActor;

public interface ProjectMemberActorRepository extends JpaRepository<ProjectMemberActor, Long> {

	List<ProjectMemberActor> findAllByProjectMemberIdIn(Collection<Long> projectMemberIds);

	void deleteAllByProjectMemberId(Long projectMemberId);
}
