package org.wonik.coreviaai_be.domain.feature.meeting.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.ActionItem;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;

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

	@Query("""
		select new org.wonik.coreviaai_be.domain.feature.meeting.repository.ActionItemMeetingRef(a.id, a.meeting.id)
		from ActionItem a
		where a.id in :ids
		""")
	List<ActionItemMeetingRef> findMeetingIdsByIdIn(@Param("ids") Collection<Long> ids);
}
