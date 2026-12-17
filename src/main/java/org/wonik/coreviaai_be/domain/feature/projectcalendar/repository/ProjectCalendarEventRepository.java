package org.wonik.coreviaai_be.domain.feature.projectcalendar.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.entity.ProjectCalendarEvent;

public interface ProjectCalendarEventRepository extends JpaRepository<ProjectCalendarEvent, Long> {

	@Query("""
		select e from ProjectCalendarEvent e
		where e.projectId = :projectId
		  and e.startAt < :to
		  and e.endAt > :from
		order by e.startAt asc, e.id asc
		""")
	List<ProjectCalendarEvent> findOverlapping(
		@Param("projectId") Long projectId,
		@Param("from") Instant from,
		@Param("to") Instant to
	);
}
