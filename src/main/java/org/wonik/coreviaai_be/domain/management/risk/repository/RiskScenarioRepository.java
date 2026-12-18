package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskScenario;

/**
 * 리스크 개선 시나리오 저장 및 조회.
 *
 * 프로젝트와 기준 스냅샷 범위를 함께 적용한다.
 */
public interface RiskScenarioRepository
        extends JpaRepository<RiskScenario, Long> {

    /**
     * 동일 기준 분석에 저장된 시나리오 목록.
     *
     * 최근 저장 순으로 조회한다.
     */
    Page<RiskScenario>
            findByProjectIdAndBaseSnapshotIdOrderByIdDesc(

                    Long projectId,

                    Long baseSnapshotId,

                    Pageable pageable);

    /**
     * 시나리오 상세 조회.
     */
    Optional<RiskScenario>
            findByProjectIdAndBaseSnapshotIdAndId(

                    Long projectId,

                    Long baseSnapshotId,

                    Long id);

    /**
     * 동일 기준 분석에 속하는 시나리오 비교 조회.
     */
    List<RiskScenario>
            findAllByProjectIdAndBaseSnapshotIdAndIdIn(

                    Long projectId,

                    Long baseSnapshotId,

                    Collection<Long> ids);
}