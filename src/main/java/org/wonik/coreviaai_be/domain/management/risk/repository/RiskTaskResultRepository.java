package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import java.util.Collection;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskTaskResult;

public interface RiskTaskResultRepository extends JpaRepository<RiskTaskResult, Long> {

	List<RiskTaskResult> findAllBySnapshotIdOrderByTaskIdAsc(Long snapshotId);

	interface JudgmentCount {
		Long getSnapshotId();
		DelayJudgment getDelayJudgment();
		ImpactStatus getImpactStatus();
		long getTotal();
	}

	@Query("""
		select t.snapshotId as snapshotId, t.delayJudgment as delayJudgment,
		t.impactStatus as impactStatus, count(t) as total
		from RiskTaskResult t where t.snapshotId in :ids
		group by t.snapshotId, t.delayJudgment, t.impactStatus
		""")
	List<JudgmentCount> countJudgments(@Param("ids") Collection<Long> ids);
}
