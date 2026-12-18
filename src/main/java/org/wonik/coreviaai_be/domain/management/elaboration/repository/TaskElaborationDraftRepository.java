package org.wonik.coreviaai_be.domain.management.elaboration.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.management.elaboration.entity.TaskElaborationDraft;

public interface TaskElaborationDraftRepository extends JpaRepository<TaskElaborationDraft, Long> {

	Optional<TaskElaborationDraft> findByIdAndProjectIdAndTaskId(Long id, Long projectId, Long taskId);
}
