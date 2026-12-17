package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.SupportAllocation;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

class RiskSupportPlanTest {

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Test
    void 지원_공수를_배정해도_전체_업무량은_유지된다() {

        var input = input(false);

        var task =
                input.projectTasks().get(0);

        var plan =
                RiskSupportPlan.create(
                        input,
                        List.of(
                                support(
                                        day(10),
                                        "2")));

        assertThat(plan.remainingMd(task))
                .isEqualByComparingTo("4");

        assertThat(plan.supportMdForTask(1L))
                .isEqualByComparingTo("2");

        assertThat(plan.primaryRemainingMd(task))
                .isEqualByComparingTo("2");

        assertThat(
                plan.primaryRemainingMd(task)
                        .add(plan.supportMdForTask(1L)))
                .isEqualByComparingTo("4");

        // 원본 업무의 예상 공수는 변경되지 않는다.
        assertThat(task.estimatedMd())
                .isEqualByComparingTo("4");
    }

    @Test
    void 지원_인력의_필요_공수가_증가한다() {

        var plan =
                RiskSupportPlan.create(
                        input(false),
                        List.of(
                                support(
                                        day(10),
                                        "2")));

        assertThat(
                plan.supportMdForPersonInPeriod(
                        12L,
                        day(10),
                        day(16)))
                .isEqualByComparingTo("2");

        assertThat(plan.slots())
                .hasSize(2);

        assertThat(plan.slots().get(0).date())
                .isEqualTo(day(10));

        assertThat(plan.slots().get(1).date())
                .isEqualTo(day(11));
    }

    @Test
    void 지원_기간에_주말은_포함하지_않는다() {

        var plan =
                RiskSupportPlan.create(
                        input(false),
                        List.of(
                                support(
                                        day(11),
                                        "2")));

        assertThat(plan.slots().get(0).date())
                .isEqualTo(day(11));

        assertThat(plan.slots().get(1).date())
                .isEqualTo(day(14));
    }

    @Test
    void 지원_공수를_반영하면_예상_완료일이_단축된다() {

        var input = input(false);

        var task =
                input.projectTasks().get(0);

        var before =
                RiskSupportPlan.empty()
                        .forecast(
                                task,
                                day(10),
                                BASE);

        var plan =
                RiskSupportPlan.create(
                        input,
                        List.of(
                                support(
                                        day(10),
                                        "2")));

        var after =
                plan.forecast(
                        task,
                        day(10),
                        BASE);

        assertThat(before.expectedEnd())
                .isEqualTo(day(15));

        assertThat(after.expectedEnd())
                .isEqualTo(day(11));

        assertThat(after.expectedWorkdays())
                .isEqualTo(2);
    }

    @Test
    void 지원_업무가_늦게_끝나면_그_날까지_완료되지_않는다() {

        var input = input(false);

        var task =
                input.projectTasks().get(0);

        var plan =
                RiskSupportPlan.create(
                        input,
                        List.of(
                                support(
                                        day(14),
                                        "2")));

        var forecast =
                plan.forecast(
                        task,
                        day(10),
                        BASE);

        assertThat(forecast.primaryExpectedEnd())
                .isEqualTo(day(11));

        assertThat(forecast.supportExpectedEnd())
                .isEqualTo(day(15));

        assertThat(forecast.expectedEnd())
                .isEqualTo(day(15));
    }

    @Test
    void 다른_프로젝트_업무로_가용_공수가_없으면_지원을_거부한다() {

        var input = input(true);

        assertThatThrownBy(() ->
                RiskSupportPlan.create(
                        input,
                        List.of(
                                support(
                                        day(10),
                                        "2"))))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 지원_공수가_업무_잔여량을_초과하면_거부한다() {

        assertThatThrownBy(() ->
                RiskSupportPlan.create(
                        input(false),
                        List.of(
                                support(
                                        day(10),
                                        "5"))))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 선행_업무가_끝나기_전의_지원을_거부한다() {

        var input = input(false);

        var plan =
                RiskSupportPlan.create(
                        input,
                        List.of(
                                support(
                                        day(10),
                                        "2")));

        assertThatThrownBy(() ->
                plan.forecast(
                        input.projectTasks().get(0),
                        day(14),
                        BASE))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 동일_담당자의_중복_지원으로_하루_가용량을_초과하면_거부한다() {

        assertThatThrownBy(() ->
                RiskSupportPlan.create(
                        input(false),
                        List.of(
                                support(day(10), "1"),
                                support(day(10), "1"))))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 분석_기간을_넘기는_지원_조건을_거부한다() {

        assertThatThrownBy(() ->
                RiskSupportPlan.create(
                        input(false),
                        List.of(
                                support(day(16), "2"))))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    private static SupportAllocation support(
            final LocalDate start,
            final String md) {

        return new SupportAllocation(
                1L,
                12L,
                start,
                new BigDecimal(md));
    }

    private static RiskInput input(
            final boolean busySupporter) {

        var target =
                new TaskInput(
                        1L,
                        1L,
                        11L,
                        day(10),
                        day(15),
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

        List<TaskInput> projectTasks =
                List.of(
                        target,
                        supporterTask);

        List<TaskInput> personTasks =
                new ArrayList<>(projectTasks);

        if (busySupporter) {

            personTasks.add(
                    new TaskInput(
                            100L,
                            2L,
                            12L,
                            day(10),
                            day(11),
                            new BigDecimal("2"),
                            0,
                            false));
        }

        return new RiskInput(
                1L,
                day(18),
                BASE,
                projectTasks,
                personTasks,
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
                        day(16)));
    }

    private static LocalDate day(
            final int day) {

        return LocalDate.of(2026, 12, day);
    }
}