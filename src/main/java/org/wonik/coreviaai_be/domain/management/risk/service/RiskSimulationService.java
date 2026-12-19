package org.wonik.coreviaai_be.domain.management.risk.service;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.RiskScoreCalculator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.TaskRiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Evaluation;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 리스크 개선 시뮬레이션 서비스.
 *
 * 저장된 수동 분석 입력을 바탕으로 가상의 조건을 계산한다.
 * 실제 업무와 기준 계획, 분석 이력은 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskSimulationService {

    private final ProjectAccessPolicy accessPolicy;
    private final ProjectFeatureAssignmentRepository features;
    private final RiskSnapshotRepository snapshots;
    private final ObjectMapper objectMapper;

    /**
     * 시뮬레이션 실행 및 비교 결과 반환.
     */
    @Transactional(readOnly = true)
    public SimulationView simulate(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId,
            final List<Change> changes) {

        requireAccess(viewerId, projectId);

        final RiskSnapshot snapshot =
                requireSnapshot(projectId, snapshotId);

        final RiskInput original =
                restoreInput(snapshot);

        final Evaluation evaluation =
                evaluate(original, changes);

        verifyOriginalResult(
                snapshot,
                evaluation.before());

        return toView(
                snapshot,
                original,
                changes,
                evaluation);
    }

    /**
     * 기존 수동 분석 입력을 복원한다.
     *
     * 현재 WBS로 입력을 다시 만들지 않아
     * 분석 시점이 서로 다른 결과를 비교하지 않는다.
     */
    RiskInput restoreInput(
            final RiskSnapshot snapshot) {

        if (!snapshot.isManualAnalysis()
                || snapshot.getAnalysisInput() == null) {

            throw new CustomException(
                    ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
        }

        if (!RiskRecalcWorker.RULE_VERSION.equals(
                snapshot.getRuleVersion())) {

            throw new CustomException(
                    ErrorCode.CONCURRENT_MODIFICATION);
        }

        final RiskInput input =
                objectMapper.readValue(
                        snapshot.getAnalysisInput(),
                        RiskInput.class);

        if (input == null

                || input.projectId() != snapshot.getProjectId()

                || !Objects.equals(
                        input.baseDate(),
                        snapshot.getBaseDate())

                || !Objects.equals(
                        input.analysisPeriod().startDate(),
                        snapshot.getAnalysisStartDate())

                || !Objects.equals(
                        input.analysisPeriod().endDate(),
                        snapshot.getAnalysisEndDate())) {

            throw new IllegalStateException(
                    "저장된 분석 입력과 스냅샷이 일치하지 않습니다.");
        }

        return input;
    }

    /**
     * 가상 조건 계산.
     *
     * 대응 우선순위 및 시나리오 저장에서도 재사용한다.
     */
    Evaluation evaluate(
            final RiskInput original,
            final List<Change> changes) {

        try {

            return RiskSimulationEngine.evaluate(
                    original,
                    changes);

        } catch (IllegalArgumentException ex) {

            throw new CustomException(
                    ErrorCode.INVALID_RISK_SIMULATION,
                    ex);

        } catch (IllegalStateException ex) {

            // 선후행 관계 또는 담당자 순서에 순환이 있는 경우
            if (ex.getMessage() != null
                    && ex.getMessage().contains("순환")) {

                throw new CustomException(
                        ErrorCode.INVALID_RISK_SIMULATION,
                        ex);
            }

            throw ex;
        }
    }

    /**
     * 분석 당시 결과가 동일하게 재현되는지 확인한다.
     */
    void verifyOriginalResult(
            final RiskSnapshot snapshot,
            final RiskResult before) {

        BigDecimal restoredScore =
                before.scoreBasis() == null

                        ? null

                        : RiskScoreCalculator.storageScore(before.scoreBasis().total());

        final BigDecimal storedScore =
                snapshot.getRiskScore();

        boolean scoreMatches =
                restoredScore == null

                        ? storedScore == null

                        : storedScore != null
                                && restoredScore.compareTo(
                                        storedScore) == 0;

        if (!scoreMatches

                || !Objects.equals(
                        before.projectExpectedEnd(),
                        snapshot.getProjectExpectedEnd())

                || before.projectDelayDays()
                        != snapshot.getProjectDelayDays()

                || before.tasks().size()
                        != snapshot.getTaskCount()) {

            throw new CustomException(
                    ErrorCode.CONCURRENT_MODIFICATION);
        }
    }

    /**
     * 가상 시뮬레이션 및 조회용 접근 권한.
     *
     * 프로젝트 공개 범위에 따라 상세 분석 정보를
     * 조회할 수 있는 사용자에게 허용한다.
     */
    void requireAccess(
            final Long viewerId,
            final Long projectId) {

        accessPolicy.requireRiskDetails(
                viewerId,
                projectId);

        if (!features.existsByProjectIdAndFeature(
                projectId,
                ProjectFeature.WBS)) {

            throw new CustomException(
                    ErrorCode.FEATURE_DISABLED);
        }
    }

    /**
     * 저장 등 관리 작업은 기존 내부 PM 권한을 유지한다.
     */
    void requireManageAccess(
            final Long viewerId,
            final Long projectId) {

        requireAccess(
                viewerId,
                projectId);

        if (!accessPolicy.isPm(
                viewerId,
                projectId)) {

            throw new CustomException(
                    ErrorCode.PROJECT_PM_ONLY);
        }
    }

    /**
     * 동일 프로젝트의 저장된 수동 분석 결과만 허용한다.
     */
    RiskSnapshot requireSnapshot(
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
     * 사용자 응답 구성.
     *
     * 엔진 입력에 포함된 다른 프로젝트 업무 원문은 반환하지 않는다.
     */
    SimulationView toView(
            final RiskSnapshot snapshot,
            final RiskInput original,
            final List<Change> changes,
            final Evaluation evaluation) {

        final AnalysisSide before =
                AnalysisSide.from(
                        evaluation.before());

        final AnalysisSide after =
                AnalysisSide.from(
                        evaluation.after());

        final Integer displayReduction =
                before.riskScore() == null
                        || after.riskScore() == null

                        ? null

                        : before.riskScore()
                                - after.riskScore();

        return new SimulationView(

                snapshot.getId(),
                snapshot.getProjectId(),

                original.baseDate(),

                original.analysisPeriod().startDate(),
                original.analysisPeriod().endDate(),

                original.approvedPlan() == null

                        ? null

                        : "V" + original.approvedPlan().version(),

                snapshot.getRuleVersion(),

                List.copyOf(changes),

                before,
                after,

                evaluation.riskReduction(),
                displayReduction);
    }

    /**
     * 변경 전 또는 변경 후 개별 분석 결과.
     */
    public record AnalysisSide(

            Integer riskScore,
            BigDecimal exactRiskScore,

            LocalDate projectPlannedEnd,
            LocalDate projectExpectedEnd,

            int projectDelayDays,

            int delayedCount,
            int delayRiskCount,
            int progressBehindCount,
            int overloadedCount,

            Integer affectedMilestones,
            Integer affectedSuccessors,

            RiskScoreBasis scoreBasis,

            List<TaskRiskResult> tasks,
            List<PersonLoadResult> persons) {

        /** 저장된 원점수로 표시값만 보정한다. 이전 시나리오의 원본 JSON은 수정하지 않는다. */
        AnalysisSide withConsistentDisplayScore() {
            if (exactRiskScore == null) {
                return this;
            }
            final Integer corrected = RiskScoreCalculator.displayScore(exactRiskScore);
            if (java.util.Objects.equals(corrected, riskScore)) {
                return this;
            }
            return new AnalysisSide(corrected, exactRiskScore, projectPlannedEnd, projectExpectedEnd,
                    projectDelayDays, delayedCount, delayRiskCount, progressBehindCount, overloadedCount,
                    affectedMilestones, affectedSuccessors, scoreBasis, tasks, persons);
        }

        static AnalysisSide from(
                final RiskResult result) {

            final RiskScoreBasis basis =
                    result.scoreBasis();

            final BigDecimal exactScore =
                    basis == null
                            ? null
                            : basis.total();

            final Integer displayScore =
                    RiskScoreCalculator.displayScore(exactScore);

            final int delayed =
                    count(
                            result,
                            DelayJudgment.DELAY_OCCURRED);

            final int delayRisk =
                    count(
                            result,
                            DelayJudgment.DELAY_RISK);

            final int behind =
                    count(
                            result,
                            DelayJudgment.PROGRESS_BEHIND);

            final int overloaded =
                    (int) result.persons()
                            .stream()
                            .filter(person ->
                                    person.judgment()
                                            == OverloadJudge.Judgment.OVERLOAD_RISK)
                            .count();

            return new AnalysisSide(

                    displayScore,
                    exactScore,

                    result.projectPlannedEnd(),
                    result.projectExpectedEnd(),
                    result.projectDelayDays(),

                    delayed,
                    delayRisk,
                    behind,
                    overloaded,

                    basis == null
                            ? null
                            : basis.lateMilestones(),

                    basis == null
                            ? null
                            : basis.affectedSuccessors(),

                    basis,

                    result.tasks(),
                    result.persons());
        }

        private static int count(
                final RiskResult result,
                final DelayJudgment judgment) {

            return (int) result.tasks()
                    .stream()
                    .filter(task ->
                            task.delayJudgment() == judgment)
                    .count();
        }
    }

    /**
     * 시뮬레이션 응답.
     *
     * riskReduction: 실제 계산 점수 차이
     * displayRiskReduction: 표시용 정수 점수 차이
     */
    public record SimulationView(

            Long snapshotId,
            Long projectId,

            LocalDate baseDate,
            LocalDate startDate,
            LocalDate endDate,

            String planVersion,
            String ruleVersion,

            List<Change> changes,

            AnalysisSide before,
            AnalysisSide after,

            BigDecimal riskReduction,
            Integer displayRiskReduction) {

        SimulationView withConsistentDisplayScores() {
            final AnalysisSide correctedBefore = before.withConsistentDisplayScore();
            final AnalysisSide correctedAfter = after.withConsistentDisplayScore();
            final Integer correctedReduction = correctedBefore.riskScore() == null
                    || correctedAfter.riskScore() == null ? null
                    : correctedBefore.riskScore() - correctedAfter.riskScore();
            if (correctedBefore == before && correctedAfter == after
                    && java.util.Objects.equals(displayRiskReduction, correctedReduction)) {
                return this;
            }
            return new SimulationView(snapshotId, projectId, baseDate, startDate, endDate,
                    planVersion, ruleVersion, changes, correctedBefore, correctedAfter,
                    riskReduction, correctedReduction);
        }
    }
}
