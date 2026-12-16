package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskTaskResult;

public interface RiskTaskResultRepository extends JpaRepository<RiskTaskResult, Long> {

	List<RiskTaskResult> findAllBySnapshotIdOrderByTaskIdAsc(Long snapshotId);
}
