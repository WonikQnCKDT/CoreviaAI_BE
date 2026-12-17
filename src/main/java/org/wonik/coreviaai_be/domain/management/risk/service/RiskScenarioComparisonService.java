package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 동일한 기준 분석으로 저장된 개선 시나리오를 비교한다.
 *
 * 기존 프로젝트 데이터, 분석 스냅샷 및 저장된 시나리오는
 * 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RiskScenarioComparisonService {

    public static final int MIN_SCENARIOS = 2;
    public static final int MAX_SCENARIOS = 5;

    private final RiskScenarioService scenarioService;

    /**
     * 동일 프로젝트 및 동일 기준 스냅샷의 시나리오 비교.
     *
     * @param viewerId 조회 요청 사용자
     * @param projectId 프로젝트 ID
     * @param snapshotId 기준 분석 스냅샷 ID
     * @param scenarioIds 비교할 시나리오 ID 목록
     */
    public ComparisonView compare(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId,
            final List<Long> scenarioIds) {

        validateScenarioIds(scenarioIds);

        // 기존 시나리오 조회 서비스의 권한 검사 및
        // 프로젝트·스냅샷 범위 검증을 그대로 재사용한다.
        final List<ScenarioView> scenarios =
                scenarioIds.stream()
                        .map(scenarioId ->
                                scenarioService.find(
                                        viewerId,
                                        projectId,
                                        snapshotId,
                                        scenarioId))
                        .toList();

        // 화면 표시용 정수 점수가 아닌 실제 산출값을 사용한다.
        final BigDecimal maxRiskReduction =
                scenarios.stream()
                        .map(scenario ->
                                scenario.simulation()
                                        .riskReduction())
                        .filter(Objects::nonNull)
                        .max(BigDecimal::compareTo)
                        .orElse(null);

        // 점수 감소 효과가 없거나 비교할 수 없는 경우
        // 특정 시나리오를 우수 시나리오로 지정하지 않는다.
        final List<Long> bestScenarioIds =
                findBestScenarioIds(
                        scenarios,
                        maxRiskReduction);

        return new ComparisonView(
                projectId,
                snapshotId,
                scenarios.size(),
                maxRiskReduction,
                bestScenarioIds,
                scenarios);
    }

    private static List<Long> findBestScenarioIds(
            final List<ScenarioView> scenarios,
            final BigDecimal maxRiskReduction) {

        if (maxRiskReduction == null
                || maxRiskReduction.signum() <= 0) {

            return List.of();
        }

        return scenarios.stream()
                .filter(scenario -> {

                    final BigDecimal reduction =
                            scenario.simulation()
                                    .riskReduction();

                    return reduction != null
                            && reduction.compareTo(
                                    maxRiskReduction) == 0;
                })
                .map(ScenarioView::scenarioId)
                .toList();
    }

    private static void validateScenarioIds(
            final List<Long> scenarioIds) {

        if (scenarioIds == null
                || scenarioIds.size() < MIN_SCENARIOS
                || scenarioIds.size() > MAX_SCENARIOS) {

            throw new CustomException(
                    ErrorCode.RISK_SCENARIO_COMPARE_INVALID);
        }

        if (scenarioIds.stream()
                .anyMatch(id -> id == null || id <= 0L)) {

            throw new CustomException(
                    ErrorCode.RISK_SCENARIO_COMPARE_INVALID);
        }

        if (new HashSet<>(scenarioIds).size()
                != scenarioIds.size()) {

            throw new CustomException(
                    ErrorCode.RISK_SCENARIO_COMPARE_INVALID);
        }
    }

    /**
     * 저장된 시나리오의 비교 결과.
     *
     * bestScenarioIds는 실제 위험 점수 감소량이
     * 최대이면서 양수인 시나리오의 ID 목록이다.
     */
    public record ComparisonView(
            Long projectId,
            Long baseSnapshotId,
            int scenarioCount,
            BigDecimal maxRiskReduction,
            List<Long> bestScenarioIds,
            List<ScenarioView> scenarios
    ) {

        public ComparisonView {

            bestScenarioIds =
                    List.copyOf(bestScenarioIds);

            scenarios =
                    List.copyOf(scenarios);
        }
    }
}