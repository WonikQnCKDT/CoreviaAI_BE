package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import java.util.Collection;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;

public interface RiskPersonLoadResultRepository extends JpaRepository<RiskPersonLoadResult, Long> {

	List<RiskPersonLoadResult> findAllBySnapshotIdOrderByPersonIdAsc(Long snapshotId);

	interface LoadCount {
		Long getSnapshotId();
		long getTotal();
	}

	@Query("""
		select p.snapshotId as snapshotId, count(p) as total from RiskPersonLoadResult p
		where p.snapshotId in :ids and p.judgment = :judgment group by p.snapshotId
		""")
	List<LoadCount> countByJudgment(@Param("ids") Collection<Long> ids,
		@Param("judgment") OverloadJudge.Judgment judgment);
}
