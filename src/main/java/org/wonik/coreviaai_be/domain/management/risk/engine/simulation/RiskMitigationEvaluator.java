package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.RiskScoreCalculator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;

import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.TaskRiskResult;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;

/**
 * 대응 방안별 예상 위험 감소 효과 산출.
 *
 * 기존 RiskSimulationEngine을 재사용하며
 * 위험 판정 기준과 위험 점수 계산식을 변경하지 않는다.
 *
 * 실제 업무 데이터와 기준 분석 결과를 변경하지 않는다.
 */
public final class RiskMitigationEvaluator {

    private RiskMitigationEvaluator() {
    }

    /**
     * 대응 방안 평가 상태.
     */
    public enum EvaluationStatus {

        IMPROVED,

        NO_CHANGE,

        WORSENED,

        NOT_SCORED
    }

    /**
     * 대응 방안 후보.
     *
     * 하나의 대응 방안에 여러 가상 변경 조건을
     * 포함할 수 있다.
     */
    public record Candidate(
            String candidateId,
            String title,
            List<Change> changes) {

        public Candidate {

            if (candidateId == null
                    || candidateId.isBlank()) {

                throw new IllegalArgumentException(
                        "대응 방안 ID는 필수입니다.");
            }

            if (title == null
                    || title.isBlank()) {

                throw new IllegalArgumentException(
                        "대응 방안 명칭은 필수입니다.");
            }

            if (changes == null
                    || changes.isEmpty()) {

                throw new IllegalArgumentException(
                        "대응 방안 변경 조건은 필수입니다.");
            }

            changes = List.copyOf(changes);
        }
    }

    /**
     * 대응 방안별 예상 개선 효과.
     *
     * 순위 비교에는 소수점 반올림 전의
     * 실제 계산 점수를 사용한다.
     */
    public record Assessment(
            Candidate candidate,
            EvaluationStatus status,
            ImpactStatus impactScope,

            BigDecimal beforeScore,
            BigDecimal afterScore,
            BigDecimal riskReduction,

            Integer displayBeforeScore,
            Integer displayAfterScore,
            Integer displayRiskReduction,

            LocalDate beforeExpectedEnd,
            LocalDate afterExpectedEnd,

            int beforeDelayDays,
            int afterDelayDays) {
    }

    /**
     * 최종 대응 우선순위.
     */
    public record RankedResponse(
            int priority,
            Assessment assessment) {
    }

    /**
     * 동일한 기준 분석에 가상 대응 방안을 적용한다.
     */
    public static Assessment evaluate(
            final RiskInput original,
            final Candidate candidate) {

        if (original == null || candidate == null) {

            throw new IllegalArgumentException(
                    "기준 분석과 대응 방안은 필수입니다.");
        }

        final var evaluation =
                RiskSimulationEngine.evaluate(
                        original,
                        candidate.changes());

        return assess(candidate, evaluation);
    }

    // Reuse the same simulation when the generator also checks personnel safety.
    static Assessment assess(Candidate candidate, RiskSimulationEngine.Evaluation evaluation) {
        final RiskResult before =
                evaluation.before();

        final RiskResult after =
                evaluation.after();

        final BigDecimal beforeScore =
                score(before);

        final BigDecimal afterScore =
                score(after);

        final BigDecimal reduction =
                beforeScore == null || afterScore == null
                        ? null
                        : beforeScore.subtract(afterScore);

        final Integer displayBefore =
                displayScore(beforeScore);

        final Integer displayAfter =
                displayScore(afterScore);

        final Integer displayReduction =
                displayBefore == null || displayAfter == null
                        ? null
                        : displayBefore - displayAfter;

        return new Assessment(
                candidate,
                status(reduction),
                findImpactScope(
                        before,
                        candidate.changes()),

                beforeScore,
                afterScore,
                reduction,

                displayBefore,
                displayAfter,
                displayReduction,

                before.projectExpectedEnd(),
                after.projectExpectedEnd(),

                before.projectDelayDays(),
                after.projectDelayDays());
    }

    /**
     * 복수 대응 방안을 동일 기준으로 평가한다.
     */
    public static List<Assessment> evaluateAll(
            final RiskInput original,
            final List<Candidate> candidates) {

        if (original == null || candidates == null) {

            throw new IllegalArgumentException(
                    "기준 분석과 대응 방안 목록은 필수입니다.");
        }

        return candidates.stream()
                .map(candidate ->
                        evaluate(original, candidate))
                .toList();
    }

    /**
     * 감소 효과가 확인된 대응 방안만 순위를 부여한다.
     */
    public static List<RankedResponse> rank(
            final List<Assessment> assessments) {

        return rank(assessments, (a, b) -> 0);
    }

    static List<RankedResponse> rank(List<Assessment> assessments, Comparator<Assessment> tieBreaker) {
        final List<Assessment> ordered =
                assessments.stream()

                        // 개선 효과가 있는 대응 방안만 선정
                        .filter(assessment ->
                                assessment.status()
                                        == EvaluationStatus.IMPROVED)

                        .sorted(Comparator

                                // 실제 위험 감소 점수 내림차순
                                .comparing(
                                        Assessment::riskReduction,
                                        Comparator.reverseOrder())

                                // 동점이면 영향 범위 우선
                                .thenComparingInt(assessment ->
                                        impactRank(
                                                assessment.impactScope()))

                                .thenComparingInt(Assessment::afterDelayDays)
                                .thenComparing(Assessment::afterExpectedEnd, Comparator.nullsLast(Comparator.naturalOrder()))
                                .thenComparing(tieBreaker)

                                // 동률이면 대응 방안 ID 순
                                .thenComparing(assessment ->
                                        assessment.candidate()
                                                .candidateId()))

                        .toList();

        return java.util.stream.IntStream
                .range(0, ordered.size())
                .mapToObj(index ->
                        new RankedResponse(
                                index + 1,
                                ordered.get(index)))
                .toList();
    }

    /**
     * 승인 기준 계획이 없어 점수가 미산정된 경우
     * null을 유지한다.
     */
    private static BigDecimal score(
            final RiskResult result) {

        return result.scoreBasis() == null
                ? null
                : result.scoreBasis().total();
    }

    /**
     * 사용자 화면에 표시할 정수 위험 점수.
     */
    private static Integer displayScore(
            final BigDecimal score) {

        return RiskScoreCalculator.displayScore(score);
    }

    /**
     * 개선 여부를 판정한다.
     */
    private static EvaluationStatus status(
            final BigDecimal reduction) {

        if (reduction == null) {

            return EvaluationStatus.NOT_SCORED;
        }

        if (reduction.signum() > 0) {

            return EvaluationStatus.IMPROVED;
        }

        if (reduction.signum() < 0) {

            return EvaluationStatus.WORSENED;
        }

        return EvaluationStatus.NO_CHANGE;
    }

    /**
     * 대응 대상 업무의 기존 영향 범위 중
     * 가장 높은 영향 범위를 사용한다.
     */
    private static ImpactStatus findImpactScope(
            final RiskResult before,
            final List<Change> changes) {

        return before.tasks()
                .stream()

                .filter(task ->
                        changes.stream()
                                .anyMatch(change ->
                                        change.taskId() != null
                                                && change.taskId()
                                                        == task.taskId()))

                .map(TaskRiskResult::impactStatus)

                .min(Comparator.comparingInt(
                        RiskMitigationEvaluator::impactRank))

                .orElse(ImpactStatus.NONE);
    }

    /**
     * 위험 감소 점수가 동일한 경우 적용하는 순위.
     */
    private static int impactRank(
            final ImpactStatus scope) {

        return switch (scope) {

            case PROJECT_END -> 0;

            case MILESTONE -> 1;

            case SUCCESSOR -> 2;

            case NONE -> 3;
        };
    }
}
