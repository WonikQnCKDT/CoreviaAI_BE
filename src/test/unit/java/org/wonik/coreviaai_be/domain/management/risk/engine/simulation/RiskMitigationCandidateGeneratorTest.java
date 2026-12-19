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

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;

class RiskMitigationCandidateGeneratorTest {

    @Test
    void classifiesKnownSupportConstraintsWithoutLeakingRawMessage() {
        assertThat(RiskMitigationCandidateGenerator.classify("지원 담당자의 예상 업무 일정과 지원 일정이 충돌합니다. 날짜: 2026-12-10"))
                .isEqualTo(RiskMitigationCandidateGenerator.RejectionReason.SCHEDULE_CONFLICT);
        assertThat(RiskMitigationCandidateGenerator.classify("지원 공수가 잔여 예상 공수를 초과합니다."))
                .isEqualTo(RiskMitigationCandidateGenerator.RejectionReason.EXCEEDS_REMAINING_EFFORT);
        assertThat(RiskMitigationCandidateGenerator.classify("지원 시작일은 분석 기준일 이후이며 업무 시작일 이후여야 합니다."))
                .isEqualTo(RiskMitigationCandidateGenerator.RejectionReason.BEFORE_ALLOWED_START);
        assertThat(RiskMitigationCandidateGenerator.classify("unknown"))
                .isEqualTo(RiskMitigationCandidateGenerator.RejectionReason.OTHER_CONSTRAINT);
    }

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

    @Test
    void excludesPeopleOutsideCurrentMembershipAndAccountsForEvaluations() {
        var denied = RiskMitigationCandidateGenerator.generate(supportInput(true), id -> id == 11L, c -> 0);
        assertThat(denied.recommendations()).isEmpty();
        assertThat(denied.diagnostics().evaluatedCount()).isZero();
        var allowed = RiskMitigationCandidateGenerator.generate(supportInput(true), id -> id == 12L, c -> 0);
        assertThat(allowed.recommendations()).isNotEmpty();
        var d = allowed.diagnostics();
        assertThat(d.evaluatedCount()).isEqualTo(d.invalidCount() + d.noImprovementCount()
                + d.laterEndCount() + d.overloadTransferCount() + d.acceptedCount());
        assertThat(d.invalidReasons().values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(d.invalidCount());
    }

    @Test
    void rejectsOverloadTransferEvenWhenHeadcountDoesNotChange() {
        var normal = org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge.Judgment.NORMAL;
        var over = org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge.Judgment.OVERLOAD_RISK;
        var before = new org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult(
                1, BASE, day(18), day(18), 0, List.of(), List.of(
                new org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult(11, null, null, null, null, over),
                new org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult(12, null, null, null, null, normal)));
        var after = new org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult(
                1, BASE, day(18), day(18), 0, List.of(), List.of(
                new org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult(11, null, null, null, null, normal),
                new org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult(12, null, null, null, null, over)));
        assertThat(RiskMitigationCandidateGenerator.introducesOverload(before, after)).isTrue();
        assertThat(RiskMitigationCandidateGenerator.introducesOverload(before, before)).isFalse();
    }

    @Test
    void usesFractionalDailyCapacityWithoutChangingExistingWork() {
        // P11: a two-day job needs 6 MD, and both possible helpers already have
        // fractional daily demand. A contiguous 1-MD allocation is not feasible.
        var jobs = List.of(
                new TaskInput(1, 1, 11L, day(7), day(11), new BigDecimal("4"), 60, false),
                task(2, 12, 14, 15, "6"),
                task(3, 12, 17, 17, "1"),
                task(4, 12, 18, 18, "1"),
                task(5, 11, 14, 18, "2"),
                task(6, 13, 10, 16, "1"),
                new TaskInput(7, 1, 14L, day(7), day(16), new BigDecimal("3"), 50, false));
        var original = new RiskInput(1, day(18), BASE, jobs, jobs,
                List.of(new org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput(1, 2),
                        new org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput(2, 3),
                        new org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput(3, 4)),
                List.of(new org.wonik.coreviaai_be.domain.management.risk.engine.input.MilestoneInput(1, day(17), java.util.Set.of(3L)),
                        new org.wonik.coreviaai_be.domain.management.risk.engine.input.MilestoneInput(2, day(18), java.util.Set.of(4L))),
                new ApprovedPlan(1, day(18), 7, 4, 2),
                new RiskAnalysisPeriod(day(10), day(16)));
        var result = RiskMitigationCandidateGenerator.generate(original);
        var daily = result.recommendations().stream().map(r -> r.assessment())
                .filter(a -> a.candidate().candidateId().startsWith("DAILY-SUPPORT-")).toList();
        assertThat(daily).isNotEmpty();
        for (var assessment : daily) {
            var slots = assessment.candidate().changes();
            assertThat(slots).hasSizeBetween(1, 15);
            for (var slot : slots) {
                long id = slot.assigneeIds().iterator().next();
                assertThat(slot.estimatedMd()).isPositive().isLessThanOrEqualTo(
                        RiskMitigationCandidateGenerator.dailyCapacity(original, id, slot.startDate()));
            }
            var replay = org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine
                    .evaluate(original, slots);
            assertThat(replay.riskReduction()).isEqualByComparingTo(assessment.riskReduction());
            assertThat(RiskMitigationCandidateGenerator.introducesOverload(replay.before(), replay.after())).isFalse();
        }
        assertThat(original.projectTasks()).isEqualTo(jobs);
        assertThat(result.evaluatedCount()).isLessThanOrEqualTo(60);
    }

    @Test
    void dailyCapacityCountsOtherProjectsAndNeverRoundsUp() {
        var own = task(1, 11, 10, 11, "1");
        var ext = new TaskInput(2, 2, 11L, day(10), day(10), new BigDecimal("0.3333"), 0, false);
        var original = new RiskInput(1, day(18), BASE, List.of(own), List.of(own, ext),
                List.of(), List.of());
        assertThat(RiskMitigationCandidateGenerator.dailyCapacity(original, 11L, day(10)))
                .isEqualByComparingTo("0.16");
        assertThat(RiskMitigationCandidateGenerator.dailyCapacity(original, 11L, day(11)))
                .isEqualByComparingTo("0.50");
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