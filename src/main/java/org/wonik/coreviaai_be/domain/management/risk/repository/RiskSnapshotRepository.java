package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;

public interface RiskSnapshotRepository
        extends JpaRepository<RiskSnapshot, Long> {

    /**
     * 프로젝트 최신 자동 분석 결과.
     */
    @Query("""
            select s from RiskSnapshot s, ProjectRiskLatest l
            where l.projectId = :projectId
            and s.projectId = l.projectId
            and s.id = l.snapshotId
            """)
    Optional<RiskSnapshot> findLatestForProject(
            @Param("projectId") Long projectId);

    /**
     * 프로젝트 목록용 최신 분석 일괄 조회.
     */
    @Query("""
            select s from RiskSnapshot s, ProjectRiskLatest l
            where l.projectId in :projectIds
            and s.projectId = l.projectId
            and s.id = l.snapshotId
            """)
    List<RiskSnapshot> findLatestForProjects(
            @Param("projectIds") Set<Long> projectIds);

    /**
     * 동일 프로젝트 내 특정 분석 결과 조회.
     */
    Optional<RiskSnapshot> findByProjectIdAndId(
            Long projectId,
            Long id);

    /**
     * 기존 공식 위험 점수 이력.
     * 수동 분석 결과를 섞지 않는다.
     */
    @Query("""
            select s from RiskSnapshot s
            where s.projectId = :projectId
            and s.analysisRequestedBy is null
            order by s.calculatedAt desc, s.id desc
            """)
    List<RiskSnapshot> findScoreHistory(
            @Param("projectId") Long projectId,
            Pageable pageable);

    @Query("""
            select s from RiskSnapshot s
            where s.projectId = :projectId
            and s.analysisRequestedBy is null
            and (
                s.calculatedAt < :calculatedAt
                or (
                    s.calculatedAt = :calculatedAt
                    and s.id < :snapshotId
                )
            )
            order by s.calculatedAt desc, s.id desc
            """)
    List<RiskSnapshot> findScoreHistoryAfter(
            @Param("projectId") Long projectId,
            @Param("calculatedAt") Instant calculatedAt,
            @Param("snapshotId") Long snapshotId,
            Pageable pageable);

    /** 프로젝트별 공식 분석 회차: 조회 페이지의 가장 오래된 스냅샷까지의 저장 건수. */
    @Query("""
            select count(s) from RiskSnapshot s
            where s.projectId = :projectId
            and s.analysisRequestedBy is null
            and (s.calculatedAt < :calculatedAt
                or (s.calculatedAt = :calculatedAt and s.id <= :snapshotId))
            """)
    long countOfficialThrough(
            @Param("projectId") Long projectId,
            @Param("calculatedAt") Instant calculatedAt,
            @Param("snapshotId") Long snapshotId);

    /**
     * PM이 실행한 수동 분석 이력.
     */
    @Query("""
            select s from RiskSnapshot s
            where s.projectId = :projectId
            and s.analysisRequestedBy is not null
            order by s.calculatedAt desc, s.id desc
            """)
    List<RiskSnapshot> findManualAnalysisHistory(
            @Param("projectId") Long projectId,
            Pageable pageable);

    /**
     * 특정 수동 분석 결과 조회.
     */
    Optional<RiskSnapshot>
            findByProjectIdAndIdAndAnalysisRequestedByIsNotNull(
                    Long projectId,
                    Long id);

    /**
     * 보고서에 포함할 이전 분석 이력 조회.
     *
     * - 동일 프로젝트만 조회
     * - 자동 분석과 수동 분석을 구분
     * - 선택한 분석 이후의 결과 제외
     * - 최신 분석부터 정렬
     */
    @Query("""
            select s from RiskSnapshot s
            where s.projectId = :projectId
            and (
                (
                    :manual = true
                    and s.analysisRequestedBy is not null
                )
                or (
                    :manual = false
                    and s.analysisRequestedBy is null
                )
            )
            and (
                s.calculatedAt < :calculatedAt
                or (
                    s.calculatedAt = :calculatedAt
                    and s.id < :snapshotId
                )
            )
            order by s.calculatedAt desc, s.id desc
            """)
    List<RiskSnapshot> findReportHistoryBefore(
            @Param("projectId") Long projectId,
            @Param("manual") boolean manual,
            @Param("calculatedAt") Instant calculatedAt,
            @Param("snapshotId") Long snapshotId,
            Pageable pageable);
}