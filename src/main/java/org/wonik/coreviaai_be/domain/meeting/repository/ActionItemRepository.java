package org.wonik.coreviaai_be.domain.meeting.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.meeting.entity.ActionItem;
import org.wonik.coreviaai_be.domain.meeting.entity.type.ActionItemStatus;

public interface ActionItemRepository extends JpaRepository<ActionItem, Long> {

	@Query("""
		select a from ActionItem a
		where a.meeting.projectId = :projectId
		  and a.status = :status
		  and a.taskId is null
		order by a.id asc
		""")
	List<ActionItem> findOpenUnregistered(
		@Param("projectId") Long projectId,
		@Param("status") ActionItemStatus status
	);

	@Query("""
		select a from ActionItem a
		where a.taskId = :taskId
		  and a.meeting.projectId = :projectId
		order by a.id asc
		""")
	List<ActionItem> findPointingAtTask(@Param("projectId") Long projectId, @Param("taskId") Long taskId);
}
