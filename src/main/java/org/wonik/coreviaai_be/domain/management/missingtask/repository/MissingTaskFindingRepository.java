package org.wonik.coreviaai_be.domain.management.missingtask.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskFinding;

public interface MissingTaskFindingRepository extends JpaRepository<MissingTaskFinding, Long> {

	boolean existsByProjectIdAndDetectedOn(Long projectId, LocalDate detectedOn);

	List<MissingTaskFinding> findAllByProjectIdAndDetectedOn(Long projectId, LocalDate detectedOn);

	@Query("""
		select f from MissingTaskFinding f
		where f.projectId = :projectId
		  and f.detectedOn = :detectedOn
		  and (:assigneeUserId is null or f.assigneeUserId = :assigneeUserId)
		  and (:cursorId is null or f.id > :cursorId)
		order by f.id asc
		""")
	List<MissingTaskFinding> findPage(
		@Param("projectId") Long projectId,
		@Param("detectedOn") LocalDate detectedOn,
		@Param("assigneeUserId") Long assigneeUserId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
