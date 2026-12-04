package org.wonik.coreviaai_be.domain.project.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.project.entity.PhaseGateHistory;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseGateEventType;

public interface PhaseGateHistoryRepository extends JpaRepository<PhaseGateHistory, Long> {

	/** 단계 이력(커서, id 내림차순 = 최신순). 호출자가 size + 1개를 요청한다. */
	@Query("""
		select h from PhaseGateHistory h
		where h.phaseId = :phaseId
		  and (:cursorId is null or h.id < :cursorId)
		order by h.id desc
		""")
	List<PhaseGateHistory> findPageByPhaseId(
		@Param("phaseId") Long phaseId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);

	Optional<PhaseGateHistory> findFirstByPhaseIdAndEventTypeOrderByIdDesc(Long phaseId, PhaseGateEventType eventType);
}
