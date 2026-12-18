package org.wonik.coreviaai_be.domain.management.risk.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectSummaryResult;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDashboardSummary;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskTaskResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskTaskResultRepository.JudgmentCount;
import org.wonik.global.common.type.SystemRole;

import lombok.RequiredArgsConstructor;

/**
 * 저장된 리스크 분석 결과를 집계한다.
 *
 * 프로젝트 목록 및 상세 화면에서
 * 동일한 분석 스냅샷을 사용한다.
 *
 * 별도의 판정이나 데이터 저장을 수행하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskDashboardQueryService {

    private final ProjectAccessPolicy accessPolicy;
    private final RiskSnapshotRepository snapshots;
    private final RiskTaskResultRepository taskResults;
    private final RiskPersonLoadResultRepository personResults;

    /**
     * ProjectQueryService가 프로젝트 가시성을
     * 검증한 현재 페이지의 리스크 요약.
     */
    @Transactional(readOnly = true)
    public Map<Long, RiskDashboardSummary> summariesForVisiblePage(
            final Long viewerId,
            final List<ProjectSummaryResult> visiblePage) {

        if (visiblePage.isEmpty()) {
            return Map.of();
        }

        final var viewer =
                accessPolicy.getViewer(viewerId);

        final Set<Long> ids =
                visiblePage.stream()
                        .map(p -> p.project().getId())
                        .collect(Collectors.toSet());

        /*
         * visiblePage는 기존 프로젝트 공개 범위
         * 검증을 완료한 프로젝트 목록이다.
         *
         * 일반 사내 사용자에게 PM 여부와 관계없이
         * 리스크 상세 집계를 제공한다.
         *
         * 외부 계정 및 경영진은 기존 제한을 유지한다.
         */
        final boolean full =
                !viewer.isExternal()
                        && viewer.getSystemRole()
                                == SystemRole.USER;

        final Set<Long> fullIds =
                full
                        ? ids
                        : Set.of();

        return summarize(
                snapshots.findLatestForProjects(ids),
                fullIds);
    }

    /**
     * 권한 검증 후 선택된 분석 스냅샷의 요약.
     */
    RiskDashboardSummary summary(
            final RiskSnapshot snapshot,
            final boolean full) {

        return summarize(
                List.of(snapshot),

                full
                        ? Set.of(snapshot.getProjectId())
                        : Set.of())

                .get(snapshot.getProjectId());
    }

    /**
     * 분석 스냅샷의 업무별 상세 결과.
     */
    List<RiskTaskDetailResponse> tasks(
            final Long snapshotId) {

        return taskResults
                .findAllBySnapshotIdOrderByTaskIdAsc(
                        snapshotId)

                .stream()
                .map(RiskTaskDetailResponse::from)
                .toList();
    }

    private Map<Long, RiskDashboardSummary> summarize(
            final List<RiskSnapshot> rows,
            final Set<Long> fullIds) {

        if (rows.isEmpty()) {
            return Map.of();
        }

        final var ids =
                rows.stream()
                        .map(RiskSnapshot::getId)
                        .toList();

        final var counts =
                taskResults.countJudgments(ids)
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        JudgmentCount::getSnapshotId));

        final var fullSnapshotIds =
                rows.stream()

                        .filter(row ->
                                fullIds.contains(
                                        row.getProjectId()))

                        .map(RiskSnapshot::getId)
                        .toList();

        final Map<Long, Long> loads =
                fullSnapshotIds.isEmpty()

                        ? Map.of()

                        : personResults.countByJudgment(
                                        fullSnapshotIds,
                                        OverloadJudge.Judgment.OVERLOAD_RISK)

                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                RiskPersonLoadResultRepository.LoadCount::getSnapshotId,
                                                RiskPersonLoadResultRepository.LoadCount::getTotal));

        return rows.stream()
                .collect(Collectors.toMap(

                        RiskSnapshot::getProjectId,

                        row -> {

                            final var taskCounts =
                                    counts.getOrDefault(
                                            row.getId(),
                                            List.of());

                            // 조회 제한과 실제 0명을 구분한다.
                            final Long overload =
                                    fullIds.contains(
                                            row.getProjectId())

                                            ? loads.getOrDefault(
                                                    row.getId(),
                                                    0L)

                                            : null;

                            return new RiskDashboardSummary(

                                    row.getId(),
                                    row.getBaseDate(),
                                    row.getCalculatedAt(),
                                    row.getRuleVersion(),

                                    RiskScoreQueryService.displayScore(row),

                                    row.getTaskCount(),

                                    delay(
                                            taskCounts,
                                            DelayJudgment.DELAY_OCCURRED),

                                    delay(
                                            taskCounts,
                                            DelayJudgment.DELAY_RISK),

                                    delay(
                                            taskCounts,
                                            DelayJudgment.PROGRESS_BEHIND),

                                    delay(
                                            taskCounts,
                                            DelayJudgment.NORMAL),

                                    delay(
                                            taskCounts,
                                            DelayJudgment.COMPLETED),

                                    overload,

                                    impact(
                                            taskCounts,
                                            ImpactStatus.PROJECT_END),

                                    impact(
                                            taskCounts,
                                            ImpactStatus.MILESTONE),

                                    impact(
                                            taskCounts,
                                            ImpactStatus.SUCCESSOR),

                                    row.getProjectPlannedEnd(),
                                    row.getProjectExpectedEnd(),
                                    row.getProjectDelayDays());
                        }));
    }

    private static long delay(
            final List<JudgmentCount> counts,
            final DelayJudgment kind) {

        return counts.stream()

                .filter(c ->
                        c.getDelayJudgment() == kind)

                .mapToLong(JudgmentCount::getTotal)
                .sum();
    }

    private static long impact(
            final List<JudgmentCount> counts,
            final ImpactStatus kind) {

        return counts.stream()

                .filter(c ->
                        c.getImpactStatus() == kind)

                .mapToLong(JudgmentCount::getTotal)
                .sum();
    }
}