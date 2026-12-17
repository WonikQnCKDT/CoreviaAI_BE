package org.wonik.coreviaai_be.domain.management.risk.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;

public interface RiskSnapshotRepository extends JpaRepository<RiskSnapshot, Long> {
}
