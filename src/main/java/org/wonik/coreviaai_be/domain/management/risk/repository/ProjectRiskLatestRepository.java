package org.wonik.coreviaai_be.domain.management.risk.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;

public interface ProjectRiskLatestRepository extends JpaRepository<ProjectRiskLatest, Long> {
}
