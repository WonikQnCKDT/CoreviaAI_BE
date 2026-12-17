package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.EvaluationStatus;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.ChangeType;

class RiskMitigationCandidateGeneratorTest {

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Test
    void automaticallyRecommendsAvailableSupporter() {

        RiskInput original =
                supportInput(true);

        var result =
                RiskMitigationCandidateGenerator.generate(
                        original);

        assertThat(result.scoreAvailable())
                .isTrue();

        assertThat(result.evaluatedCount())
                .isPositive();

        assertThat(result.recommendations())
                .isNotEmpty();

        var first =
                result.recommendations().get(0);

        assertThat(first.priority())
                .isEqualTo(1);

        var assessment =
                first.assessment();

        assertThat(assessment.status())
                .isEqualTo(
                        EvaluationStatus.IMPROVED);

        assertThat(assessment.riskReduction())
                .isPositive();

        var change =
                assessment.candidate()
                        .changes()
                        .get(0);

        assertThat(change.type())
                .isEqualTo(
                        ChangeType.SUPPORT);

        assertThat(change.taskId())
                .isEqualTo(1L);

        assertThat(change.assigneeIds())
                .containsExactly(12L);

        assertThat(change.estimatedMd())
                .isEqualByComparingTo("2");
    }

    @Test
    void recommendsReassignmentForUnstartedTask() {

        var primaryTask1 =
                task(
                        1L,
                        11L,
                        10,
                        11,
                        "2");

        var primaryTask2 =
                task(
                        2L,
                        11L,
                        10,
                        11,
                        "2");

        var helperTask =
                task(
                        3L,
                        12L,
                        17,
                        18,
                        "1");

        var original =
                input(
                        List.of(
                                primaryTask1,
                                primaryTask2,
                                helperTask),
                        true,
                        2);

        var result =
                RiskMitigationCandidateGenerator.generate(
                        original);

        assertThat(
                result.recommendations()
                        .stream()

                        .flatMap(item ->
                                item.assessment()
                                        .candidate()
                                        .changes()
                                        .stream())

                        .anyMatch(change ->
                                change.type()
                                        == ChangeType.ASSIGNEES

                                && change.assigneeIds()
                                        .contains(12L)))

                .isTrue();
    }

    @Test
    void doesNotRecommendPrimaryAssigneeAsSupporter() {

        var original =
                supportInput(true);

        var result =
                RiskMitigationCandidateGenerator.generate(
                        original);

        assertThat(
                result.recommendations()
                        .stream()

                        .flatMap(item ->
                                item.assessment()
                                        .candidate()
                                        .changes()
                                        .stream())

                        .filter(change ->
                                change.type()
                                        == ChangeType.SUPPORT)

                        .noneMatch(change ->
                                change.assigneeIds()
                                        .contains(11L)))

                .isTrue();
    }

    @Test
    void returnsNoRecommendationWhenNoAvailablePersonExists() {

        var overloaded =
                task(
                        1L,
                        11L,
                        10,
                        11,
                        "4");

        var original =
                input(
                        List.of(overloaded),
                        true,
                        1);

        var result =
                RiskMitigationCandidateGenerator.generate(
                        original);

        assertThat(result.scoreAvailable())
                .isTrue();

        assertThat(result.recommendations())
                .isEmpty();
    }

    @Test
    void doesNotRecommendArtificialProgressOrEffortChanges() {

        var result =
                RiskMitigationCandidateGenerator.generate(
                        supportInput(true));

        // 실제 추천 결과가 존재하는지 확인한다.
        assertThat(result.recommendations())
                .isNotEmpty();

        /*
         * 모든 자동 추천은 지원 인력 투입 또는
         * 담당자 재배정이어야 한다.
         *
         * 두 유형이 반드시 동시에 존재할
         * 필요는 없다.
         */
        assertThat(
                result.recommendations()
                        .stream()

                        .flatMap(item ->
                                item.assessment()
                                        .candidate()
                                        .changes()
                                        .stream())

                        .map(change ->
                                change.type())

                        .toList())

                .allMatch(type ->
                        type == ChangeType.SUPPORT

                                || type
                                        == ChangeType.ASSIGNEES);
    }

    @Test
    void preservesOriginalInput() {

        RiskInput original =
                supportInput(true);

        var before =
                original.projectTasks();

        RiskMitigationCandidateGenerator.generate(
                original);

        assertThat(original.projectTasks())
                .isEqualTo(before);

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
    void returnsNotScoredWithoutApprovedPlan() {

        var result =
                RiskMitigationCandidateGenerator.generate(
                        supportInput(false));

        assertThat(result.scoreAvailable())
                .isFalse();

        assertThat(result.evaluatedCount())
                .isZero();

        assertThat(result.recommendations())
                .isEmpty();
    }

    @Test
    void returnsDeterministicRecommendations() {

        RiskInput original =
                supportInput(true);

        var first =
                RiskMitigationCandidateGenerator.generate(
                        original);

        var second =
                RiskMitigationCandidateGenerator.generate(
                        original);

        assertThat(first)
                .isEqualTo(second);
    }

    private static RiskInput supportInput(
            final boolean approved) {

        return input(
                List.of(
                        task(
                                1L,
                                11L,
                                10,
                                11,
                                "4"),

                        task(
                                2L,
                                12L,
                                17,
                                18,
                                "1")),
                approved,
                2);
    }

    private static RiskInput input(
            final List<TaskInput> tasks,
            final boolean approved,
            final int assigneeCount) {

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
                                tasks.size(),
                                assigneeCount,
                                0)
                        : null,

                new RiskAnalysisPeriod(
                        day(10),
                        day(11)));
    }

    private static TaskInput task(
            final long id,
            final long assignee,
            final int start,
            final int end,
            final String md) {

        return new TaskInput(
                id,
                1L,
                assignee,
                day(start),
                day(end),
                new BigDecimal(md),
                0,
                false);
    }

    private static LocalDate day(
            final int day) {

        return LocalDate.of(
                2026,
                12,
                day);
    }
}