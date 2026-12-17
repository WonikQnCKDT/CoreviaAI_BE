package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.ChangeType;

class RiskSimulationEngineTest {

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Test
    void 예상_공수를_변경하면_위험_감소_점수를_계산한다() {

        RiskInput original = input();

        var result =
                RiskSimulationEngine.evaluate(
                        original,
                        List.of(
                                effort(1L, "2")));

        assertThat(result.riskReduction())
                .isPositive();

        assertThat(result.after().scoreBasis().total())
                .isLessThan(
                        result.before().scoreBasis().total());

        assertThat(
                original.projectTasks()
                        .get(0)
                        .estimatedMd())
                .isEqualByComparingTo("4");

        assertThat(
                result.changedInput()
                        .projectTasks()
                        .get(0)
                        .estimatedMd())
                .isEqualByComparingTo("2");

        assertThat(
                result.changedInput().approvedPlan())
                .isEqualTo(original.approvedPlan());

        assertThat(
                result.changedInput().analysisPeriod())
                .isEqualTo(original.analysisPeriod());
    }

    @Test
    void 예상_공수가_증가하면_위험이_증가할_수_있다() {

        var original = input();

        var result =
                RiskSimulationEngine.evaluate(
                        original,
                        List.of(
                                effort(2L, "20")));

        assertThat(result.riskReduction())
                .isNegative();
    }

    @Test
    void 담당자_변경_시_다른_프로젝트_업무를_유지한다() {

        var change =
                new Change(
                        ChangeType.ASSIGNEES,
                        1L,
                        Set.of(12L),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);

        var result =
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(change));

        assertThat(
                result.changedInput()
                        .projectTasks()
                        .get(0)
                        .assigneeIds())
                .containsExactly(12L);

        assertThat(
                result.changedInput()
                        .personTasks()
                        .stream()
                        .filter(task -> task.projectId() == 2L)
                        .toList())
                .hasSize(1);

        assertThat(
                result.changedInput()
                        .personTasks()
                        .stream()
                        .filter(task -> task.id() == 1L)
                        .toList())
                .hasSize(1);

        assertThat(
                result.after()
                        .persons()
                        .get(0)
                        .personId())
                .isEqualTo(12L);
    }

    @Test
    void 여러_변경_조건을_동시에_적용한다() {

        var complete =
                new Change(
                        ChangeType.PROGRESS,
                        1L,
                        null,
                        null,
                        null,
                        null,
                        100,
                        null,
                        null);

        var changeEffort =
                effort(2L, "0.5");

        var result =
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(complete, changeEffort));

        assertThat(
                result.changedInput()
                        .projectTasks()
                        .get(0)
                        .completed())
                .isTrue();

        assertThat(
                result.changedInput()
                        .projectTasks()
                        .get(1)
                        .estimatedMd())
                .isEqualByComparingTo("0.5");

        assertThat(result.riskReduction())
                .isPositive();
    }

    @Test
    void 프로젝트_종료일을_변경해도_승인_계획은_유지된다() {

        var original = input();

        var change =
                new Change(
                        ChangeType.PROJECT_END,
                        null,
                        null,
                        null,
                        null,
                        day(21),
                        null,
                        null,
                        null);

        var result =
                RiskSimulationEngine.evaluate(
                        original,
                        List.of(change));

        assertThat(
                result.changedInput().projectPlannedEnd())
                .isEqualTo(day(21));

        assertThat(
                result.changedInput()
                        .approvedPlan()
                        .plannedEnd())
                .isEqualTo(day(18));

        assertThat(
                result.after()
                        .scoreBasis()
                        .approvedEnd())
                .isEqualTo(day(18));
    }

    @Test
    void 신규_가상_업무와_선행_관계를_추가한다() {

        var change =
                new Change(
                        ChangeType.ADD_TASK,
                        -1L,
                        Set.of(12L),
                        new BigDecimal("2"),
                        day(16),
                        day(18),
                        null,
                        Set.of(2L),
                        "추가 검증");

        var result =
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(change));

        assertThat(
                result.changedInput().projectTasks())
                .hasSize(3);

        assertThat(
                result.changedInput().projectTasks())
                .anyMatch(task ->
                        task.id() == -1L);

        assertThat(
                result.changedInput().dependencies())
                .anyMatch(dependency ->
                        dependency.predecessorId() == 2L
                                && dependency.successorId() == -1L);
    }

    @Test
    void 기준_분석에_없는_담당자_배정을_거부한다() {

        var change =
                new Change(
                        ChangeType.ASSIGNEES,
                        1L,
                        Set.of(999L),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(change)))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 순환_선행_관계를_거부한다() {

        var first =
                new Change(
                        ChangeType.PREDECESSORS,
                        1L,
                        null,
                        null,
                        null,
                        null,
                        null,
                        Set.of(2L),
                        null);

        var second =
                new Change(
                        ChangeType.PREDECESSORS,
                        2L,
                        null,
                        null,
                        null,
                        null,
                        null,
                        Set.of(1L),
                        null);

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(first, second)))
                .isInstanceOf(
                        IllegalStateException.class);
    }

    @Test
    void 다른_프로젝트의_업무_변경을_거부한다() {

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(
                                effort(100L, "1"))))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    private static Change effort(
            final long taskId,
            final String md) {

        return new Change(
                ChangeType.ESTIMATED_MD,
                taskId,
                null,
                new BigDecimal(md),
                null,
                null,
                null,
                null,
                null);
    }

    private static RiskInput input() {

        var first =
                new TaskInput(
                        1L,
                        1L,
                        11L,
                        day(10),
                        day(11),
                        new BigDecimal("4"),
                        0,
                        false);

        var second =
                new TaskInput(
                        2L,
                        1L,
                        12L,
                        day(14),
                        day(14),
                        BigDecimal.ONE,
                        0,
                        false);

        var otherProjectTask =
                new TaskInput(
                        100L,
                        2L,
                        12L,
                        day(10),
                        day(11),
                        BigDecimal.ONE,
                        0,
                        false);

        return new RiskInput(
                1L,
                day(18),
                BASE,
                List.of(first, second),
                List.of(
                        first,
                        second,
                        otherProjectTask),
                List.of(),
                List.of(),

                new ApprovedPlan(
                        1,
                        day(18),
                        2,
                        2,
                        0),

                new RiskAnalysisPeriod(
                        day(10),
                        day(11)));
    }

    private static LocalDate day(
            final int day) {

        return LocalDate.of(2026, 12, day);
    }
}