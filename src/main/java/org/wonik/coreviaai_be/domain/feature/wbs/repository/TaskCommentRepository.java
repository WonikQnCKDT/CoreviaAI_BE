package org.wonik.coreviaai_be.domain.feature.wbs.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskComment;

public interface TaskCommentRepository extends Repository<TaskComment, Long> {

	TaskComment save(TaskComment comment);

	Optional<TaskComment> findByIdAndTaskId(Long id, Long taskId);

	/** 삭제되지 않은 코멘트(커서, id 오름차순). 호출자가 size + 1개를 요청한다. */
	@Query("""
		select c from TaskComment c
		where c.taskId = :taskId
		  and c.deletedAt is null
		  and (:cursorId is null or c.id > :cursorId)
		order by c.id asc
		""")
	List<TaskComment> findActivePage(
		@Param("taskId") Long taskId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
