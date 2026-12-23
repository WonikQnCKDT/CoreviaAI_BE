package org.wonik.coreviaai_be.domain.management.risk.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.DelayIndicators;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.MilestoneInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.SupportAllocation;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;

class RiskMultiAssigneeTest {
    private static final LocalDate BASE = LocalDate.of(2026, 12, 13);
    private static final LocalDate END = BASE.plusDays(5);
    private static final ApprovedPlan PLAN = new ApprovedPlan(1, END, 2, 2, 1);

    @Test
    void addingAndRemovingAssigneeRecalculatesAllRiskTypes() {
        var one = task(1, Set.of(11L), 1, 5, "8", 0, false);
        var two = task(1, Set.of(11L, 12L), 1, 5, "8", 0, false);
        var before = RiskEngine.compute(input(List.of(one)));
        var after = RiskEngine.compute(input(List.of(two)));
        var removed = RiskEngine.compute(input(List.of(one)));

        var b = before.tasks().get(0);
        var a = after.tasks().get(0);
        decimal("8", b.delay().d07());
        decimal("8", a.delay().d07());
        decimal("5", b.delay().d08());
        decimal("10", a.delay().d08());
        decimal("3", b.delay().d09());
        decimal("-2", a.delay().d09());
        decimal("160", b.delay().d10());
        decimal("80", a.delay().d10());
        assertEquals(DelayJudgment.DELAY_RISK, b.delayJudgment());
        assertEquals(DelayJudgment.NORMAL, a.delayJudgment());
        assertEquals(8, b.impact().i01());
        assertEquals(4, a.impact().i01());
        assertEquals(LocalDate.of(2026, 12, 23), before.projectExpectedEnd());
        assertEquals(LocalDate.of(2026, 12, 17), after.projectExpectedEnd());
        assertEquals(3, before.projectDelayDays());
        assertEquals(0, after.projectDelayDays());
        decimal("8", before.persons().get(0).w01());
        assertEquals(2, after.persons().size());
        for (var person : after.persons()) {
            decimal("4", person.w01());
            decimal("80", person.w04());
        }
        assertEquals(1, before.scoreBasis().overloaded());
        assertEquals(0, after.scoreBasis().overloaded());
        assertTrue(after.scoreBasis().total().compareTo(before.scoreBasis().total()) < 0);
        assertEquals(before, removed);
    }

    @Test
    void overlappingWorkReducesOnlySharedPersonsCapacity() {
        var earlier1 = task(1, Set.of(11L), 1, 3, "3", 0, false);
        var earlier2 = task(2, Set.of(11L), 2, 3, "1", 0, false);
        var target = task(3, Set.of(11L, 12L), 2, 5, "6", 0, false);
        var completed = task(4, Set.of(12L), 1, 5, "1", 100, true);
        var delay = DelayIndicators.compute(target, BASE, List.of(earlier1, earlier2, target, completed));
        // 4일 중 A는 2일, B는 4일. A의 중복 업무 날짜는 한 번만 제외.
        decimal("6", delay.d08());
        decimal("0", delay.d09());
        assertFalse(delay.zeroCapacity());
    }

    @Test
    void successorAndMilestoneReflectShorterForecast() {
        var one = task(1, Set.of(11L), 1, 4, "8", 0, false);
        var two = task(1, Set.of(11L, 12L), 1, 4, "8", 0, false);
        var successor = task(2, Set.of(13L), 5, 5, "1", 0, false);
        var before = RiskEngine.compute(linked(one, successor));
        var after = RiskEngine.compute(linked(two, successor));
        assertTrue(before.tasks().get(0).impact().i06() > 0);
        assertEquals(0, after.tasks().get(0).impact().i06());
        assertTrue(before.tasks().get(0).impact().i07() > 0);
        assertEquals(0, after.tasks().get(0).impact().i07());
        assertEquals(END, after.projectExpectedEnd());
    }

    @Test
    void simulatedAssigneeChangeMatchesActualInputAndSupportUsesAllPrimaryWorkers() {
        var one = task(1, Set.of(11L), 1, 5, "8", 0, false);
        var two = task(1, Set.of(11L, 12L), 1, 5, "8", 0, false);
        var eligible = task(2, Set.of(12L), 1, 1, "0", 100, true);
        var original = input(List.of(one, eligible));
        var direct = RiskEngine.compute(input(List.of(two, eligible)));
        var change = new RiskSimulationEngine.Change(RiskSimulationEngine.ChangeType.ASSIGNEES,
                1L, Set.of(11L, 12L), null, null, null, null, null, null);
        var evaluation = RiskSimulationEngine.evaluate(original, List.of(change));
        assertEquals(direct, evaluation.after());
        assertTrue(evaluation.riskReduction().signum() > 0);

        var helper = task(3, Set.of(13L), 1, 1, "0", 100, true);
        var supported = RiskEngine.compute(input(List.of(two, helper)),
                List.of(new SupportAllocation(1, 13, BASE.plusDays(1), new BigDecimal("2"))));
        assertEquals(3, supported.tasks().get(0).impact().i01());
        decimal("8", supported.tasks().get(0).delay().d07());
        decimal("12", supported.tasks().get(0).delay().d08());
        decimal("3", supported.persons().get(0).w01());
        decimal("3", supported.persons().get(1).w01());
        decimal("2", supported.persons().get(2).w01());
    }

    @Test
    void unassignedAndAlreadyLateKeepExistingRules() {
        var unassigned = task(1, Set.of(), 1, 5, "2", 0, false);
        var delay = DelayIndicators.compute(unassigned, BASE, List.of(unassigned));
        decimal("0", delay.d08());
        assertTrue(delay.zeroCapacity());
        var late = task(2, Set.of(11L, 12L), -6, -3, "4", 50, false);
        var result = RiskEngine.compute(input(List.of(late))).tasks().get(0);
        assertTrue(result.delay().d11() > 0);
        decimal("0", result.delay().d08());
        assertEquals(DelayJudgment.DELAY_OCCURRED, result.delayJudgment());
    }

    private static RiskInput linked(TaskInput first, TaskInput successor) {
        var tasks = List.of(first, successor);
        return new RiskInput(1, END, BASE, tasks, tasks, List.of(new DependencyInput(1, 2)),
                List.of(new MilestoneInput(1, END, Set.of(2L))), PLAN);
    }

    private static RiskInput input(List<TaskInput> tasks) {
        return new RiskInput(1, END, BASE, tasks, tasks, List.of(), List.of(), PLAN);
    }

    private static TaskInput task(long id, Set<Long> people, int start, int end, String effort,
            int progress, boolean done) {
        return new TaskInput(id, 1, people, BASE.plusDays(start), BASE.plusDays(end),
                new BigDecimal(effort), progress, done);
    }

    private static void decimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }
}
