package org.wonik.coreviaai_be.domain.management.risk.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.ChangeType;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;

import lombok.RequiredArgsConstructor;

/**
 * 정량 검증이 완료된 자동 대응 방안의
 * LLM 기반 설명 제공 서비스.
 *
 * 기존 대응 방안, 위험 점수 및 우선순위는
 * 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskMitigationExplanationService {

    private final RiskMitigationRecommendationService recommendationService;

    private final RiskMitigationGenerator generator;

    /**
     * 대응 방안별 설명.
     */
    public record Explanation(
            String candidateId,
            int priority,
            String rationale,
            String assumption) {
    }

    /**
     * 원본 정량 분석 결과와 설명을 분리해 반환한다.
     */
    public record ExplanationView(
            RecommendationView analysis,
            String source,
            List<Explanation> explanations) {
    }

    /**
     * LLM 설명 생성.
     *
     * 모델 호출 전에 기존 조회 서비스에서
     * 프로젝트 권한 및 기준 분석을 검증한다.
     *
     * LLM 호출 중에는 DB 트랜잭션을
     * 별도로 유지하지 않는다.
     */
    public ExplanationView explain(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId) {

        final RecommendationView analysis =
                recommendationService.recommend(
                        viewerId,
                        projectId,
                        snapshotId);

        final List<RankedResponse> recommendations =
                analysis.recommendations();

        // 점수가 미산정되거나 개선 방안이 없는 경우
        // 불필요한 모델 호출을 하지 않는다.
        if (!analysis.scoreAvailable()
                || recommendations.isEmpty()) {

            return new ExplanationView(
                    analysis,
                    "RULE_BASED",
                    List.of());
        }

        final List<RiskMitigationGenerator.Candidate> input =
                recommendations.stream()
                        .map(this::toGeneratorCandidate)
                        .toList();

        final RiskMitigationGenerator.Result generated =
                generator.explain(input);

        final List<Explanation> explanations =
                new ArrayList<>();

        for (int i = 0;
                i < recommendations.size();
                i++) {

            final RankedResponse recommendation =
                    recommendations.get(i);

            final RiskMitigationGenerator.Suggestion suggestion =
                    generated.suggestions().get(i);

            explanations.add(
                    new Explanation(

                            recommendation.assessment()
                                    .candidate()
                                    .candidateId(),

                            recommendation.priority(),

                            suggestion.action(),

                            suggestion.assumption()));
        }

        return new ExplanationView(
                analysis,
                generated.source(),
                List.copyOf(explanations));
    }

    /**
     * LLM에 전달할 최소 정보 구성.
     *
     * 프로젝트명, 업무명, 담당자명,
     * 실제 업무 및 사용자 ID는 전달하지 않는다.
     */
    private RiskMitigationGenerator.Candidate toGeneratorCandidate(
            final RankedResponse recommendation) {

        final Assessment assessment =
                recommendation.assessment();

        final String key =
                "REC_" + recommendation.priority();

        final String types =
                assessment.candidate()
                        .changes()
                        .stream()

                        .map(change ->
                                actionLabel(
                                        change.type()))

                        .distinct()

                        .collect(
                                java.util.stream.Collectors
                                        .joining(", "));

        final String supportMd =
                assessment.candidate()
                        .changes()
                        .stream()

                        .filter(change ->
                                change.type()
                                        == ChangeType.SUPPORT)

                        .filter(change ->
                                change.estimatedMd()
                                        != null)

                        .map(change ->
                                change.estimatedMd())

                        .reduce(
                                java.math.BigDecimal.ZERO,
                                java.math.BigDecimal::add)

                        .stripTrailingZeros()
                        .toPlainString();

        final String evidence =

                "검증된 대응 방안: "
                        + types

                + ", 지원 공수: "
                        + supportMd + "MD"

                + ", 대응 대상 영향 범위: "
                        + assessment.impactScope()

                + ", 변경 전 위험 점수: "
                        + assessment.displayBeforeScore()

                + ", 변경 후 위험 점수: "
                        + assessment.displayAfterScore()

                + ", 정확한 예상 위험 감소 점수: "
                        + assessment.riskReduction()
                                .toPlainString()

                + ", 변경 전 프로젝트 예상 지연: "
                        + assessment.beforeDelayDays()
                        + "영업일"

                + ", 변경 후 프로젝트 예상 지연: "
                        + assessment.afterDelayDays()
                        + "영업일";

        final boolean support =
                assessment.candidate()
                        .changes()
                        .stream()

                        .anyMatch(change ->
                                change.type()
                                        == ChangeType.SUPPORT);

        final boolean reassignment =
                assessment.candidate()
                        .changes()
                        .stream()

                        .anyMatch(change ->
                                change.type()
                                        == ChangeType.ASSIGNEES);

        final String fallbackAction;

        final String fallbackAssumption;

        if (support && reassignment) {

            fallbackAction =
                    "추가 지원 공수 확보 및 업무 재배정을 "
                    + "함께 적용한 시뮬레이션에서 "
                    + "종합 위험 점수 감소가 확인되었습니다.";

            fallbackAssumption =
                    "지원 및 재배정 대상 인력의 실제 가용 공수, "
                    + "업무 수행 역량과 기존 담당 업무를 "
                    + "확인해야 합니다.";

        } else if (support) {

            fallbackAction =
                    "기존 업무량을 변경하지 않고 "
                    + "지원 공수를 추가한 시뮬레이션에서 "
                    + "종합 위험 점수 감소가 확인되었습니다.";

            fallbackAssumption =
                    "지원 인력의 실제 가용 공수, "
                    + "업무 수행 역량 및 협업 가능 여부를 "
                    + "확인해야 합니다.";

        } else if (reassignment) {

            fallbackAction =
                    "미착수 업무의 담당자를 재배정한 "
                    + "시뮬레이션에서 종합 위험 점수 "
                    + "감소가 확인되었습니다.";

            fallbackAssumption =
                    "재배정 대상자의 업무 수행 역량과 "
                    + "현재 업무 배정 상황을 "
                    + "확인해야 합니다.";

        } else {

            fallbackAction =
                    "가상 변경 조건을 적용한 "
                    + "시뮬레이션에서 위험 점수 "
                    + "감소가 확인되었습니다.";

            fallbackAssumption =
                    "현재 업무 데이터 및 변경 조건의 "
                    + "실제 적용 가능 여부를 "
                    + "확인해야 합니다.";
        }

        return new RiskMitigationGenerator.Candidate(
                key,
                evidence,
                fallbackAction,
                fallbackAssumption);
    }

    private String actionLabel(
            final ChangeType type) {

        return switch (type) {

            case SUPPORT ->
                    "지원 인력 투입";

            case ASSIGNEES ->
                    "담당자 재배정";

            default ->
                    type.name();
        };
    }
}