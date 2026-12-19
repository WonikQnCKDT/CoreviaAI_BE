package org.wonik.coreviaai_be.domain.management.risk.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;

import org.wonik.coreviaai_be.domain.management.risk.dto.response.OverloadPeriodResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;

import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskSnapshotWriter;

import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * PM 수동 리스크 분석 서비스.
 *
 * 분석 기간 선택, 분석 실행, 결과 저장 및 이력 조회를 담당한다.
 * 기존 자동 분석과 승인 기준 계획은 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskManualAnalysisService {

    private static final ZoneId BUSINESS_ZONE =
            ZoneId.of("Asia/Seoul");

    private final ProjectAccessPolicy accessPolicy;

    private final ProjectFeatureAssignmentRepository features;

    private final RiskInputLoader inputLoader;

    private final RiskSnapshotWriter snapshotWriter;

    private final RiskSnapshotRepository snapshots;

    private final RiskPersonLoadResultRepository personLoads;

    private final RiskScoreQueryService scoreQueryService;

    private final OverloadQueryService overloadQueryService;

    private final ObjectMapper objectMapper;

    private final Clock clock;

    /**
     * 수동 리스크 분석 실행.
     *
     * 기간을 생략하면 기본 5영업일을 사용한다.
     */
    @Transactional
    public AnalysisView analyze(
            final Long viewerId,
            final Long projectId,
            final LocalDate startDate,
            final LocalDate endDate) {

        requireAccess(viewerId, projectId);

        accessPolicy.getManagedProject(
                viewerId,
                projectId);

        final Instant calculatedAt = clock.instant();

        final LocalDate baseDate =
                calculatedAt.atZone(BUSINESS_ZONE)
                        .toLocalDate();

        final RiskAnalysisPeriod period =
                resolvePeriod(
                        baseDate,
                        startDate,
                        endDate);

        final var input =
                inputLoader.load(projectId, baseDate)
                        .orElseThrow(() ->
                                new CustomException(
                                        ErrorCode.RISK_BASELINE_INCOMPLETE));

        if (input.projectTasks().isEmpty()) {

            throw new CustomException(
                    ErrorCode.RISK_BASELINE_INCOMPLETE);
        }

        final var selectedInput =
                input.withAnalysisPeriod(period);

        final long snapshotId =
                snapshotWriter.saveManual(
                        selectedInput,
                        viewerId,
                        RiskRecalcWorker.RULE_VERSION,
                        calculatedAt);

        final RiskSnapshot snapshot =
                findManualSnapshot(
                        projectId,
                        snapshotId);

        return toView(viewerId, snapshot);
    }

    /**
     * 특정 수동 분석 결과 조회.
     *
     * 현재 WBS로 다시 계산하지 않고 저장 결과를 반환한다.
     */
    @Transactional(readOnly = true)
    public AnalysisView find(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId) {

        requireAccess(viewerId, projectId);

        return toView(
                viewerId,
                findManualSnapshot(
                        projectId,
                        snapshotId));
    }

    /**
     * 수동 분석 실행 이력 조회.
     */
    @Transactional(readOnly = true)
    public HistoryView history(
            final Long viewerId,
            final Long projectId,
            final int page,
            final int size) {

        requireAccess(viewerId, projectId);

        if (page < 0 || page > 10000
                || size < 1 || size > 100) {

            throw new CustomException(
                    ErrorCode.INVALID_RISK_HISTORY_SIZE);
        }

        final var items =
                snapshots.findManualAnalysisHistory(
                                projectId,
                                PageRequest.of(page, size))
                        .stream()
                        .map(this::toHistoryItem)
                        .toList();

        return new HistoryView(
                page,
                size,
                items);
    }

    /**
     * 기존 프로젝트 접근 권한 및 과부하 열람 권한을 적용한다.
     * 수동 분석 API는 내부 PM만 사용할 수 있다.
     */
    private void requireAccess(
            final Long viewerId,
            final Long projectId) {

        accessPolicy.getVisibleProject(
                viewerId,
                projectId);

        final var viewer =
                accessPolicy.getViewer(viewerId);

        if (viewer.isExternal()
                || viewer.getSystemRole() == SystemRole.EXECUTIVE
                || !accessPolicy.isPm(viewerId, projectId)) {

            throw new CustomException(
                    ErrorCode.PROJECT_PM_ONLY);
        }

        if (!features.existsByProjectIdAndFeature(
                projectId,
                ProjectFeature.WBS)) {

            throw new CustomException(
                    ErrorCode.FEATURE_DISABLED);
        }
    }

    /**
     * 분석 기간 검증.
     */
    private RiskAnalysisPeriod resolvePeriod(
            final LocalDate baseDate,
            final LocalDate startDate,
            final LocalDate endDate) {

        try {

            if (startDate == null && endDate == null) {

                return RiskAnalysisPeriod.defaultFor(
                        baseDate);
            }

            if (startDate == null
                    || endDate == null
                    || startDate.getYear() < 1
                    || endDate.getYear() > 9999
                    || startDate.isBefore(RiskAnalysisPeriod.defaultFor(baseDate).startDate())) {

                throw new IllegalArgumentException(
                        "Invalid analysis period");
            }

            var period =
                    new RiskAnalysisPeriod(
                            startDate,
                            endDate);

            period.validateFor(baseDate);

            return period;

        } catch (IllegalArgumentException ex) {

            throw new CustomException(
                    ErrorCode.INVALID_RISK_ANALYSIS_PERIOD);
        }
    }

    private RiskSnapshot findManualSnapshot(
            final Long projectId,
            final Long snapshotId) {

        return snapshots
                .findByProjectIdAndIdAndAnalysisRequestedByIsNotNull(
                        projectId,
                        snapshotId)
                .orElseThrow(() ->
                        new CustomException(
                                ErrorCode.RISK_SNAPSHOT_NOT_FOUND));
    }

    /**
     * 기존 위험 점수 조회 결과와
     * 저장된 담당자별 과부하 결과를 조합한다.
     */
    private AnalysisView toView(
            final Long viewerId,
            final RiskSnapshot snapshot) {

        final RiskScoreResponse result =
                scoreQueryService.find(
                        viewerId,
                        snapshot.getProjectId(),
                        snapshot.getId(),
                        true);

        final var period =
                new RiskAnalysisPeriod(
                        snapshot.getAnalysisStartDate(),
                        snapshot.getAnalysisEndDate());

        final var rows =
                personLoads.findAllBySnapshotIdOrderByPersonIdAsc(
                        snapshot.getId());

        final var ids =
                rows.stream()
                        .map(RiskPersonLoadResult::getPersonId)
                        .distinct()
                        .toList();

        final var users =
                overloadQueryService.usersById(ids);

        final var assignees =
                rows.stream()
                        .map(row -> {

                            final var user =
                                    users.get(row.getPersonId());

                            return new OverloadPeriodResponse.Assignee(
                                    row.getPersonId(),
                                    user == null
                                            ? null
                                            : user.getName(),
                                    row.getW01(),
                                    row.getW02(),
                                    row.getW03(),
                                    row.getW04(),
                                    row.getJudgment());
                        })
                        .toList();

        return new AnalysisView(
                snapshot.getId(),
                snapshot.getProjectId(),
                snapshot.getBaseDate(),
                snapshot.getCalculatedAt(),
                snapshot.getAnalysisRequestedBy(),
                period.startDate(),
                period.endDate(),
                period.workdayCount(snapshot.getBaseDate()),
                result,
                assignees);
    }

    /**
     * 수동 분석 이력 목록에는 요약 정보만 반환한다.
     */
    private HistoryItem toHistoryItem(
            final RiskSnapshot snapshot) {

        RiskScoreBasis basis = null;

        if (snapshot.getScoreBasis() != null) {

            basis = objectMapper.readValue(
                    snapshot.getScoreBasis(),
                    RiskScoreBasis.class);
        }

        final var period =
                new RiskAnalysisPeriod(
                        snapshot.getAnalysisStartDate(),
                        snapshot.getAnalysisEndDate());

        return new HistoryItem(
                snapshot.getId(),
                snapshot.getBaseDate(),
                snapshot.getCalculatedAt(),
                snapshot.getAnalysisRequestedBy(),
                period.startDate(),
                period.endDate(),
                period.workdayCount(snapshot.getBaseDate()),
                RiskScoreQueryService.displayScore(snapshot),
                basis == null
                        ? null
                        : basis.planVersion(),
                basis == null
                        ? null
                        : basis.scoreVersion(),
                snapshot.getRuleVersion(),
                snapshot.getProjectExpectedEnd());
    }

    /**
     * 수동 분석 상세 응답.
     */
    public record AnalysisView(
            Long snapshotId,
            Long projectId,
            LocalDate baseDate,
            Instant calculatedAt,
            Long requestedBy,
            LocalDate startDate,
            LocalDate endDate,
            int workdays,
            RiskScoreResponse result,
            List<OverloadPeriodResponse.Assignee> assignees) {
    }

    /**
     * 수동 분석 이력 요약.
     */
    public record HistoryItem(
            Long snapshotId,
            LocalDate baseDate,
            Instant calculatedAt,
            Long requestedBy,
            LocalDate startDate,
            LocalDate endDate,
            int workdays,
            Integer riskScore,
            String planVersion,
            String scoreVersion,
            String ruleVersion,
            LocalDate projectExpectedEnd) {
    }

    public record HistoryView(
            int page,
            int size,
            List<HistoryItem> items) {
    }
}
