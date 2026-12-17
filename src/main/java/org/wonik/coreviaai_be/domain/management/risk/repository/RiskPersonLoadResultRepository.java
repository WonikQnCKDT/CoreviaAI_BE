package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;

public interface RiskPersonLoadResultRepository extends JpaRepository<RiskPersonLoadResult, Long> {

	List<RiskPersonLoadResult> findAllBySnapshotIdOrderByPersonIdAsc(Long snapshotId);
}
