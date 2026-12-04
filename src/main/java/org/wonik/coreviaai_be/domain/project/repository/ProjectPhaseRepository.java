package org.wonik.coreviaai_be.domain.project.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;

public interface ProjectPhaseRepository extends JpaRepository<ProjectPhase, Long> {

	List<ProjectPhase> findAllByProjectIdOrderByPhaseOrder(Long projectId);

	Optional<ProjectPhase> findByIdAndProjectId(Long id, Long projectId);

	long countByProjectId(Long projectId);
}
