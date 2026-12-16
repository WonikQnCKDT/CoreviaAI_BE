package org.wonik.coreviaai_be.domain.risk.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.risk.entity.RiskSnapshot;

public interface RiskSnapshotRepository extends JpaRepository<RiskSnapshot, Long> {

	@Query("""
		select s from RiskSnapshot s, ProjectRiskLatest l
		where l.projectId = :projectId and s.projectId = l.projectId and s.id = l.snapshotId
		""")
	Optional<RiskSnapshot> findLatestForProject(@Param("projectId") Long projectId);

	@Query("""
		select s from RiskSnapshot s, ProjectRiskLatest l
		where l.projectId in :projectIds and s.projectId = l.projectId and s.id = l.snapshotId
		""")
	List<RiskSnapshot> findLatestForProjects(@Param("projectIds") java.util.Set<Long> projectIds);

	Optional<RiskSnapshot> findByProjectIdAndId(Long projectId, Long id);

	@Query("""
		select s from RiskSnapshot s where s.projectId = :projectId
		order by s.calculatedAt desc, s.id desc
		""")
	List<RiskSnapshot> findScoreHistory(@Param("projectId") Long projectId, Pageable pageable);

	@Query("""
		select s from RiskSnapshot s where s.projectId = :projectId
		and (s.calculatedAt < :calculatedAt or (s.calculatedAt = :calculatedAt and s.id < :snapshotId))
		order by s.calculatedAt desc, s.id desc
		""")
	List<RiskSnapshot> findScoreHistoryAfter(@Param("projectId") Long projectId,
		@Param("calculatedAt") Instant calculatedAt, @Param("snapshotId") Long snapshotId, Pageable pageable);
}
