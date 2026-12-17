package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskBaseline;

public interface RiskBaselineRepository extends JpaRepository<RiskBaseline, Long> {

    Optional<RiskBaseline> findFirstByProjectIdOrderByVersionDesc(Long projectId);
}
