package org.wonik.coreviaai_be.domain.management.risk.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.MilestoneInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

class RiskBaselineEngineTest {

    @Test
    void usesFixedApprovalAndDeduplicatesImpactAcrossPaths() {
        var v1 = RiskEngine.compute(input(new ApprovedPlan(1, day(14), 3, 3, 1)));
        var v2 = RiskEngine.compute(input(new ApprovedPlan(2, day(16), 3, 3, 1)));

        assertThat(v1.projectExpectedEnd()).isEqualTo(day(16));
        assertThat(v1.projectDelayDays()).isZero(); // 현재 계획 12/18은 기존 엔진 그대로
        assertThat(v1.scoreBasis().overrunWorkdays()).isEqualTo(2); // 승인 계획 12/14
        assertThat(v1.scoreBasis().affectedSuccessors()).isEqualTo(2); // B, C; C는 중복 집계하지 않음
        assertThat(v1.scoreBasis().lateMilestones()).isEqualTo(1);
        assertThat(v1.scoreBasis().planVersion()).isEqualTo("V1");
        assertThat(v2.scoreBasis().planVersion()).isEqualTo("V2");
        assertThat(v2.scoreBasis().overrunWorkdays()).isZero();
        assertThat(v1.scoreBasis().total().subtract(v2.scoreBasis().total())).isEqualByComparingTo("15");
        assertThat(v1.tasks()).isEqualTo(v2.tasks());
        assertThat(v1.persons()).isEqualTo(v2.persons());
        assertThat(v1.scoreBasis().approvedEnd()).isEqualTo(day(14));
    }

    @Test
    void keepsDetailedResultsWithoutApprovalAndDoesNotScoreEmptyWbs() {
        var noPlan = RiskEngine.compute(input(null));
        assertThat(noPlan.tasks()).hasSize(3);
        assertThat(noPlan.scoreBasis()).isNull();

        var empty = new RiskInput(1L, day(18), day(9), List.of(), List.of(), List.of(), List.of(),
                new ApprovedPlan(1, day(14), 3, 3, 1));
        assertThat(RiskEngine.compute(empty).scoreBasis()).isNull();
    }

    private static RiskInput input(final ApprovedPlan plan) {
        var tasks = List.of(
                new TaskInput(1, 1, 11L, day(9), day(10), new BigDecimal("3"), 0, false),
                new TaskInput(2, 1, 12L, day(11), day(11), BigDecimal.ONE, 0, false),
                new TaskInput(3, 1, 13L, day(14), day(14), BigDecimal.ONE, 0, false));
        return new RiskInput(1, day(18), day(9), tasks, tasks,
                List.of(new DependencyInput(1, 2), new DependencyInput(2, 3)),
                List.of(new MilestoneInput(1, day(14), Set.of(3L))), plan);
    }

    private static LocalDate day(final int day) {
        return LocalDate.of(2026, 12, day);
    }
}
