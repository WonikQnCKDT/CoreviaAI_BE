package org.wonik.coreviaai_be.domain.feature.deliverable.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.Deliverable;

import jakarta.persistence.LockModeType;

public interface DeliverableRepository extends JpaRepository<Deliverable, Long> {

	Optional<Deliverable> findByIdAndProjectId(Long id, Long projectId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from Deliverable d where d.id = :id and d.projectId = :projectId")
	Optional<Deliverable> findByIdAndProjectIdForUpdate(@Param("id") Long id, @Param("projectId") Long projectId);

	@Query("""
		select d from Deliverable d
		where d.projectId = :projectId
		  and (:cursorId is null or d.id > :cursorId)
		order by d.id asc
		""")
	List<Deliverable> findPage(
		@Param("projectId") Long projectId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
