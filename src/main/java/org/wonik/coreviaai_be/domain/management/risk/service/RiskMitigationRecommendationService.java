package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationCandidateGenerator;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;

import lombok.RequiredArgsConstructor;

/**
 * 수동 리스크 분석 결과 기반 자동 대응 방안 조회.
 *
 * 기존 시뮬레이션 접근 권한 및 분석 입력 복원
 * 기능을 재사용한다.
 *
 * 실제 업무, 기준 계획, 분석 결과는 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskMitigationRecommendationService {

    private final RiskSimulationService simulationService;

    /**
     * 저장된 수동 리스크 분석 결과를 기준으로
     * 자동 대응 방안을 생성한다.
     */
    @Transactional(readOnly = true)
    public RecommendationView recommend(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId) {

        // 프로젝트 가시성 및 내부 PM 권한 검증
        simulationService.requireAccess(
                viewerId,
                projectId);

        // 요청 프로젝트에 속한 수동 분석 결과인지 검증
        final RiskSnapshot snapshot =
                simulationService.requireSnapshot(
                        projectId,
                        snapshotId);

        // 저장된 기준 분석 입력 복원
        final RiskInput original =
                simulationService.restoreInput(
                        snapshot);

        // 저장된 분석 결과를 동일하게 재현할 수 있는지 확인
        final RiskResult before =
                RiskEngine.compute(original);

        simulationService.verifyOriginalResult(
                snapshot,
                before);

        // 대응 방안 자동 생성 및 우선순위 계산
        final var result =
                RiskMitigationCandidateGenerator.generate(
                        original);

        final BigDecimal exactRiskScore =
                before.scoreBasis() == null
                        ? null
                        : before.scoreBasis().total();

        final Integer riskScore =
                exactRiskScore == null
                        ? null
                        : exactRiskScore.setScale(
                                        0,
                                        RoundingMode.HALF_UP)
                                .intValueExact();

        return new RecommendationView(

                snapshot.getId(),
                snapshot.getProjectId(),

                original.baseDate(),

                original.analysisPeriod()
                        .startDate(),

                original.analysisPeriod()
                        .endDate(),

                original.approvedPlan() == null
                        ? null
                        : "V" + original.approvedPlan()
                                .version(),

                snapshot.getRuleVersion(),

                riskScore,
                exactRiskScore,

                before.projectExpectedEnd(),
                before.projectDelayDays(),

                result.scoreAvailable(),
                result.evaluatedCount(),
                result.searchLimited(),
                result.recommendations());
    }

    /**
     * 대응 방안 API 응답.
     *
     * 각 대응 방안의 changes 항목을 사용하면
     * 기존 시뮬레이션 API에서 세부 결과를 확인할 수 있다.
     *
     * 분석 원본 입력 및 타 프로젝트의
     * 업무 데이터는 반환하지 않는다.
     */
    public record RecommendationView(

            Long snapshotId,

            Long projectId,

            LocalDate baseDate,

            LocalDate startDate,

            LocalDate endDate,

            String planVersion,

            String ruleVersion,

            Integer riskScore,

            BigDecimal exactRiskScore,

            LocalDate projectExpectedEnd,

            int projectDelayDays,

            boolean scoreAvailable,

            int evaluatedCount,

            boolean searchLimited,

            List<RankedResponse> recommendations) {
    }
}