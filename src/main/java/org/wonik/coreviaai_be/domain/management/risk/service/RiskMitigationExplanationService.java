package org.wonik.coreviaai_be.domain.management.risk.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;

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

    private final RiskMitigationAdvisoryCache advisoryCache = new RiskMitigationAdvisoryCache();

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

    /** Project synthesis via the same authorized recommendation query. */
    public RiskMitigationProjectAdvisory.View advise(Long viewerId, Long projectId, Long snapshotId) {
        // Authorization and current candidate inputs must be checked even on a cache hit.
        var analysis = recommendationService.recommend(viewerId, projectId, snapshotId);
        var cached = advisoryCache.get(viewerId, analysis);
        if (cached != null) return cached;
        var generated = RiskMitigationProjectAdvisory.build(analysis, generator);
        advisoryCache.put(viewerId, analysis, generated);
        return generated;
    }

    /**
     * Only after an authorized report/recommendation query. No model call on a miss.
     * Full recommendation equality includes the current members/actors and candidate evidence.
     */
    public RiskMitigationProjectAdvisory.View cachedAdvice(Long viewerId, RecommendationView authorizedAnalysis) {
        return advisoryCache.get(viewerId, authorizedAnalysis);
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
                        .map(item -> toGeneratorCandidate(analysis, item))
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

                            decisionContext(analysis, recommendation)
                                    + simulationDirections(recommendation.assessment()) + workloadDirections(analysis, recommendation)
                                    + suggestion.action() + " "
                                    + quantifiedEffect(recommendation.assessment())
                                    + remainingRisk(analysis, recommendation),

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
            final RecommendationView analysis, final RankedResponse recommendation) {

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
                evidence + ". 서버 확정 변화 방향: " + simulationDirections(assessment)
                        + workloadDirections(analysis, recommendation)
                        + decisionContext(analysis, recommendation) + remainingRisk(analysis, recommendation),
                fallbackAction,
                fallbackAssumption,
                explanationFacts(analysis, recommendation, support));
    }

    static String directionCode(String name, Number before, Number after) {
        if (before == null || after == null) return name + "_UNKNOWN";
        int cmp = new java.math.BigDecimal(after.toString()).compareTo(new java.math.BigDecimal(before.toString()));
        return name + (cmp < 0 ? "_DECREASED" : cmp > 0 ? "_INCREASED" : "_UNCHANGED");
    }

    static List<String> assessmentFacts(Assessment a) {
        return List.of(directionCode("RISK_SCORE", a.beforeScore(), a.afterScore()),
                directionCode("PROJECT_DELAY", a.beforeDelayDays(), a.afterDelayDays()));
    }

    private static List<String> explanationFacts(RecommendationView analysis, RankedResponse item, boolean support) {
        List<String> facts = new ArrayList<>(assessmentFacts(item.assessment()));
        String id = item.assessment().candidate().candidateId();
        analysis.decisionSupport().taskGroups().stream().flatMap(group -> group.alternatives().stream())
                .filter(alt -> alt.candidateId().equals(id)).findFirst().ifPresentOrElse(alt -> {
                    facts.add(directionCode("HIGHEST_KNOWN_LOAD", alt.beforeWorkload().highestKnownLoadPct(),
                            alt.afterWorkload().highestKnownLoadPct()));
                    facts.add(directionCode("OVERLOADED_COUNT", alt.before().overloadedCount(), alt.after().overloadedCount()));
                }, () -> facts.add("WORKLOAD_COMPARISON_UNKNOWN"));
        if (support) facts.add("HELPER_SKILL_UNVERIFIED");
        return List.copyOf(facts);
    }

    private static String decisionContext(RecommendationView analysis, RankedResponse item) {
        String candidateId = item.assessment().candidate().candidateId();
        return analysis.decisionSupport().taskGroups().stream()
                .filter(group -> group.alternatives().stream()
                        .anyMatch(alt -> alt.candidateId().equals(candidateId)))
                .flatMap(group -> group.tasks().stream())
                .map(task -> {
                    StringBuilder context = new StringBuilder();
                    if (task.shortageMd().signum() > 0) {
                        context.append("대상 업무의 부족 공수는 ")
                                .append(task.shortageMd().stripTrailingZeros().toPlainString()).append(" MD입니다. ");
                    }
                    if (task.assigneeOverloaded()) {
                        context.append("대상 업무 담당자의 전체 배정 업무에 필요한 시간이 분석 기간의 가용 시간을 초과합니다. ")
                                .append("업무 자체의 공수 부족과는 별개이며, 프로젝트별 영향은 확인되지 않았습니다. ");
                    }
                    if (task.ownAdditionalDelayWorkdays() > 0) {
                        context.append("해당 업무의 자체 추가 예상 지연은 ").append(task.ownAdditionalDelayWorkdays()).append("영업일입니다. ");
                    }
                    if (task.affectedSuccessors() > 0 || task.affectedMilestones() > 0) {
                        context.append("영향이 예상되는 후행 업무는 ").append(task.affectedSuccessors())
                                .append("건, 마일스톤은 ").append(task.affectedMilestones()).append("건입니다. ");
                    }
                    return context.toString();
                }).collect(java.util.stream.Collectors.joining());
    }

    private static String remainingRisk(RecommendationView analysis, RankedResponse item) {
        String candidateId = item.assessment().candidate().candidateId();
        return analysis.decisionSupport().taskGroups().stream()
                .flatMap(group -> group.alternatives().stream())
                .filter(alt -> alt.candidateId().equals(candidateId))
                .findFirst()
                .map(alt -> {
                    var after = alt.after();
                    String result = " 적용 후 남을 것으로 예상되는 위험은 지연 발생 " + after.delayedCount()
                            + "건, 지연 위험 " + after.delayRiskCount()
                            + "건, 진행 부진 " + after.progressBehindCount()
                            + "건, 과부하 " + after.overloadedCount() + "명입니다.";
                    if (alt.beforeWorkload().highestKnownLoadPct() != null
                            && alt.afterWorkload().highestKnownLoadPct() != null) {
                        result += " 최고 확인 부하율의 예상 변화는 "
                                + alt.beforeWorkload().highestKnownLoadPct().stripTrailingZeros().toPlainString()
                                + "% → "
                                + alt.afterWorkload().highestKnownLoadPct().stripTrailingZeros().toPlainString()
                                + "%입니다.";
                    }
                    if (!alt.countIncreases().isEmpty()) {
                        result += " 일부 판정별 건수가 증가했으므로 상태 전환과 대응 후 남는 위험을 함께 확인하세요.";
                    }
                    if (alt.personnel().stream().anyMatch(p -> p.afterLoad() != null
                            && p.afterLoad().capacityStatus() == RiskMitigationDecisionSupport.CapacityStatus.EXHAUSTED)) {
                        result += " 투입 인력 중 분석 기간 내 추가 업무를 맡을 여유가 없는 인력이 있습니다.";
                    }
                    if (alt.personnel().stream().anyMatch(p -> p.afterLoad() != null
                            && p.afterLoad().capacityStatus() == RiskMitigationDecisionSupport.CapacityStatus.AVAILABLE)) {
                        result += " 투입 인력 중 분석 기간 내 추가 업무 여유가 남는 인력이 있습니다.";
                    }
                    if (alt.affectedPeople().stream().anyMatch(p -> p.beforeLoad() != null && p.afterLoad() != null
                            && p.beforeLoad().capacityStatus() == RiskMitigationDecisionSupport.CapacityStatus.OVERLOADED
                            && p.afterLoad().capacityStatus() == RiskMitigationDecisionSupport.CapacityStatus.EXHAUSTED)) {
                        result += " 영향 인력 중 과부하가 해소되지만 추가 업무 여유는 없는 인력이 있습니다.";
                    }
                    if (alt.personnel().stream().anyMatch(p -> p.actorMatch()
                            != RiskMitigationDecisionSupport.ActorMatch.SAME_ACTOR)) {
                        result += " 현재 역할이 다르거나 확인되지 않아 업무 수행 가능 여부를 검토하세요.";
                    }
                    if (!alt.currentMembersConfirmed()) {
                        result += " 현재 프로젝트 멤버 여부를 확인해야 합니다.";
                    }
                    return result;
                }).orElse("");
    }

    // Facts are derived from exact server values; absent comparisons never mean unchanged.
    static String direction(String name, Number before, Number after) {
        if (before == null || after == null) return name + "의 변화는 확인할 수 없습니다. ";
        int cmp = new java.math.BigDecimal(after.toString())
                .compareTo(new java.math.BigDecimal(before.toString()));
        return name + (cmp < 0 ? " 감소가 예상됩니다. " : cmp > 0 ? " 증가가 예상됩니다. " : " 변화는 없습니다. ");
    }

    static String simulationDirections(Assessment a) {
        return direction("종합 위험 점수", a.beforeScore(), a.afterScore())
                + direction("프로젝트 종료 지연", a.beforeDelayDays(), a.afterDelayDays());
    }

    private static String workloadDirections(RecommendationView analysis, RankedResponse item) {
        String candidateId = item.assessment().candidate().candidateId();
        return analysis.decisionSupport().taskGroups().stream()
                .flatMap(group -> group.alternatives().stream())
                .filter(alt -> alt.candidateId().equals(candidateId))
                .findFirst().map(alt ->
                        direction("최고 확인 부하율", alt.beforeWorkload().highestKnownLoadPct(),
                                alt.afterWorkload().highestKnownLoadPct())
                        + direction("과부하 인원", alt.before().overloadedCount(), alt.after().overloadedCount())
                        + direction("지연 발생 업무 수", alt.before().delayedCount(), alt.after().delayedCount())
                        + direction("지연 위험 업무 수", alt.before().delayRiskCount(), alt.after().delayRiskCount())
                        + direction("진행 부진 업무 수", alt.before().progressBehindCount(), alt.after().progressBehindCount()))
                .orElse("대안별 인력 부하 변화는 확인할 수 없습니다. ");
    }

    private static String quantifiedEffect(final Assessment assessment) {
        final String support = assessment.candidate().changes().stream()
                .filter(change -> change.type() == ChangeType.SUPPORT)
                .map(change -> change.estimatedMd())
                .filter(java.util.Objects::nonNull)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add)
                .stripTrailingZeros().toPlainString();

        return ("0".equals(support) ? "" : "지원 공수는 " + support + " MD입니다. ")
                + "가상 적용 시 위험 점수는 " + assessment.displayBeforeScore()
                + "점 → " + assessment.displayAfterScore() + "점"
                + " (예상 감소 " + assessment.displayRiskReduction() + "점), "
                + "예상 종료일은 " + assessment.beforeExpectedEnd()
                + " → " + assessment.afterExpectedEnd()
                + ", 예상 지연은 " + assessment.beforeDelayDays()
                + " → " + assessment.afterDelayDays() + "영업일입니다. "
                + "각 대안은 단독 적용 결과이며 실제 개선을 보장하지 않습니다.";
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