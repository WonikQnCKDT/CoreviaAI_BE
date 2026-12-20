package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Candidate;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.EvaluationStatus;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;

class RiskMitigationEvaluatorTest {

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Test
    void calculatesRiskReduction() {

        var candidate =
                supportCandidate("SUPPORT-1");

        var result =
                RiskMitigationEvaluator.evaluate(
                        input(true),
                        candidate);

        assertThat(result.status())
                .isEqualTo(EvaluationStatus.IMPROVED);

        assertThat(result.riskReduction())
                .isPositive();

        assertThat(result.riskReduction())
                .isEqualByComparingTo(
                        result.beforeScore()
                                .subtract(result.afterScore()));

        assertThat(result.displayRiskReduction())
                .isEqualTo(
                        result.displayBeforeScore()
                                - result.displayAfterScore());
    }

    @Test
    void comparesEachCandidateAgainstSameOriginalInput() {

        RiskInput original =
                input(true);

        var results =
                RiskMitigationEvaluator.evaluateAll(
                        original,
                        List.of(
                                supportCandidate("SUPPORT-1"),
                                effortCandidate(
                                        "EFFORT-1",
                                        "2")));

        assertThat(results)
                .hasSize(2);

        assertThat(results.get(0).beforeScore())
                .isEqualByComparingTo(
                        results.get(1).beforeScore());

        // 실제 기준 업무는 변경되지 않는다.
        assertThat(
                original.projectTasks()
                        .get(0)
                        .estimatedMd())
                .isEqualByComparingTo("4");

        assertThat(
                original.projectTasks()
                        .get(0)
                        .assigneeIds())
                .containsExactly(11L);
    }

    @Test
    void excludesCandidatesWithoutImprovement() {

        var unchanged =
                RiskMitigationEvaluator.evaluate(
                        input(true),
                        effortCandidate(
                                "NO-CHANGE",
                                "4"));

        var improved =
                RiskMitigationEvaluator.evaluate(
                        input(true),
                        supportCandidate(
                                "SUPPORT-1"));

        assertThat(unchanged.status())
                .isEqualTo(EvaluationStatus.NO_CHANGE);

        assertThat(unchanged.riskReduction())
                .isZero();

        var ranked =
                RiskMitigationEvaluator.rank(
                        List.of(
                                unchanged,
                                improved));

        assertThat(ranked)
                .hasSize(1);

        assertThat(ranked.get(0).priority())
                .isEqualTo(1);

        assertThat(
                ranked.get(0)
                        .assessment()
                        .candidate()
                        .candidateId())
                .isEqualTo("SUPPORT-1");
    }

    @Test
    void ranksByActualRiskReduction() {

        var small =
                assessment(
                        "SMALL",
                        "5.4",
                        ImpactStatus.PROJECT_END);

        var large =
                assessment(
                        "LARGE",
                        "10.2",
                        ImpactStatus.NONE);

        var ranked =
                RiskMitigationEvaluator.rank(
                        List.of(small, large));

        assertThat(
                ranked.stream()
                        .map(item ->
                                item.assessment()
                                        .candidate()
                                        .candidateId())
                        .toList())
                .containsExactly(
                        "LARGE",
                        "SMALL");
    }

    @Test
    void usesImpactScopeWhenReductionIsEqual() {

        var projectEnd =
                assessment(
                        "PROJECT",
                        "10",
                        ImpactStatus.PROJECT_END);

        var milestone =
                assessment(
                        "MILESTONE",
                        "10",
                        ImpactStatus.MILESTONE);

        var successor =
                assessment(
                        "SUCCESSOR",
                        "10",
                        ImpactStatus.SUCCESSOR);

        var individual =
                assessment(
                        "TASK",
                        "10",
                        ImpactStatus.NONE);

        var ranked =
                RiskMitigationEvaluator.rank(
                        List.of(
                                individual,
                                successor,
                                milestone,
                                projectEnd));

        assertThat(
                ranked.stream()
                        .map(item ->
                                item.assessment()
                                        .candidate()
                                        .candidateId())
                        .toList())
                .containsExactly(
                        "PROJECT",
                        "MILESTONE",
                        "SUCCESSOR",
                        "TASK");
    }

    @Test
    void doesNotRankWorsenedCandidates() {

        var improved =
                assessment(
                        "IMPROVED",
                        "5",
                        ImpactStatus.NONE);

        var worsened =
                new Assessment(
                        effortCandidate(
                                "WORSENED",
                                "6"),

                        EvaluationStatus.WORSENED,
                        ImpactStatus.PROJECT_END,

                        new BigDecimal("40"),
                        new BigDecimal("50"),
                        new BigDecimal("-10"),

                        40,
                        50,
                        -10,

                        day(18),
                        day(21),

                        0,
                        1);

        var ranked =
                RiskMitigationEvaluator.rank(
                        List.of(
                                worsened,
                                improved));

        assertThat(ranked)
                .hasSize(1);

        assertThat(
                ranked.get(0)
                        .assessment()
                        .candidate()
                        .candidateId())
                .isEqualTo("IMPROVED");
    }

    @Test
    void keepsMissingScoreAsNull() {

        var result =
                RiskMitigationEvaluator.evaluate(
                        input(false),
                        supportCandidate(
                                "SUPPORT-1"));

        assertThat(result.status())
                .isEqualTo(
                        EvaluationStatus.NOT_SCORED);

        assertThat(result.beforeScore())
                .isNull();

        assertThat(result.afterScore())
                .isNull();

        assertThat(result.riskReduction())
                .isNull();

        assertThat(result.displayRiskReduction())
                .isNull();

        assertThat(
                RiskMitigationEvaluator.rank(
                        List.of(result)))
                .isEmpty();
    }

    @Test
    void advisoryTieBreakerNeverOverridesActualRiskReduction() {
        var a = assessment("A", "5", ImpactStatus.NONE);
        var b = assessment("B", "5", ImpactStatus.NONE);
        var c = assessment("C", "6", ImpactStatus.NONE);
        var ranked = RiskMitigationEvaluator.rank(List.of(a, b, c),
                java.util.Comparator.comparingInt(item -> item.candidate().candidateId().equals("B") ? 0 : 1));
        assertThat(ranked.stream().map(item -> item.assessment().candidate().candidateId()).toList())
                .containsExactly("C", "B", "A");
    }

    private static Assessment assessment(
            final String id,
            final String reduction,
            final ImpactStatus scope) {

        BigDecimal before =
                new BigDecimal("40");

        BigDecimal gain =
                new BigDecimal(reduction);

        BigDecimal after =
                before.subtract(gain);

        int displayAfter =
                after.setScale(
                                0,
                                java.math.RoundingMode.HALF_UP)
                        .intValueExact();

        return new Assessment(
                effortCandidate(
                        id,
                        "2"),

                EvaluationStatus.IMPROVED,
                scope,

                before,
                after,
                gain,

                40,
                displayAfter,
                40 - displayAfter,

                day(18),
                day(18),

                0,
                0);
    }

    private static Candidate supportCandidate(
            final String id) {

        return new Candidate(
                id,
                "지원 인력 2MD 투입",
                List.of(
                        new Change(
                                ChangeType.SUPPORT,
                                1L,
                                Set.of(12L),
                                new BigDecimal("2"),
                                day(10),
                                null,
                                null,
                                null,
                                null)));
    }

    private static Candidate effortCandidate(
            final String id,
            final String effort) {

        return new Candidate(
                id,
                "예상 공수 변경",
                List.of(
                        new Change(
                                ChangeType.ESTIMATED_MD,
                                1L,
                                null,
                                new BigDecimal(effort),
                                null,
                                null,
                                null,
                                null,
                                null)));
    }

    private static RiskInput input(
            final boolean approved) {

        var target =
                new TaskInput(
                        1L,
                        1L,
                        11L,
                        day(10),
                        day(11),
                        new BigDecimal("4"),
                        0,
                        false);

        var supporterTask =
                new TaskInput(
                        2L,
                        1L,
                        12L,
                        day(17),
                        day(18),
                        BigDecimal.ONE,
                        0,
                        false);

        var tasks =
                List.of(
                        target,
                        supporterTask);

        return new RiskInput(
                1L,
                day(18),
                BASE,

                tasks,
                tasks,

                List.of(),
                List.of(),

                approved
                        ? new ApprovedPlan(
                                1,
                                day(18),
                                2,
                                2,
                                0)
                        : null,

                new RiskAnalysisPeriod(
                        day(10),
                        day(11)));
    }

    private static LocalDate day(
            final int day) {

        return LocalDate.of(
                2026,
                12,
                day);
    }
}