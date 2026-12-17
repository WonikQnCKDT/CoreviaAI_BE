package org.wonik.coreviaai_be.domain.management.risk.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

class RiskAnalysisPeriodTest {

    private static final LocalDate BASE_DATE =
            LocalDate.of(2026, 12, 9);

    @Test
    void 기본_분석_기간은_다음_영업일부터_5영업일이다() {

        var period =
                RiskAnalysisPeriod.defaultFor(BASE_DATE);

        assertThat(period.startDate())
                .isEqualTo(day(10));

        assertThat(period.endDate())
                .isEqualTo(day(16));

        assertThat(period.workdayCount(BASE_DATE))
                .isEqualTo(5);

        assertThat(period.workdays(BASE_DATE))
                .containsExactly(
                        day(10),
                        day(11),
                        day(14),
                        day(15),
                        day(16));
    }

    @Test
    void 분석_기간에_따라_가용_공수가_달라진다() {

        var period =
                new RiskAnalysisPeriod(
                        day(10),
                        day(18));

        assertThat(period.workdayCount(BASE_DATE))
                .isEqualTo(7);
    }

    @Test
    void 과거_날짜는_가용_공수에_포함하지_않는다() {

        var period =
                new RiskAnalysisPeriod(
                        day(7),
                        day(11));

        assertThat(period.workdayCount(BASE_DATE))
                .isEqualTo(2);
    }

    @Test
    void 종료일이_시작일보다_빠르면_거부한다() {

        assertThatThrownBy(() ->
                new RiskAnalysisPeriod(
                        day(18),
                        day(10)))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 분석_기간이_90일을_초과하면_거부한다() {

        assertThatThrownBy(() ->
                new RiskAnalysisPeriod(
                        day(10),
                        day(10).plusDays(90)))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 기준일_이후_영업일이_없으면_거부한다() {

        var past =
                new RiskAnalysisPeriod(
                        day(1),
                        day(8));

        var weekend =
                new RiskAnalysisPeriod(
                        day(12),
                        day(13));

        assertThatThrownBy(() ->
                past.validateFor(BASE_DATE))
                .isInstanceOf(
                        IllegalArgumentException.class);

        assertThatThrownBy(() ->
                weekend.validateFor(BASE_DATE))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 기본_분석과_동일한_기간을_지정하면_동일한_결과를_반환한다() {

        RiskInput input = input();

        var defaultResult =
                RiskEngine.compute(input);

        var selectedResult =
                RiskEngine.compute(
                        input.withAnalysisPeriod(
                                new RiskAnalysisPeriod(
                                        day(10),
                                        day(16))));

        assertThat(selectedResult)
                .isEqualTo(defaultResult);
    }

    @Test
    void 기간_변경은_과부하와_종합_위험_점수에_반영된다() {

        RiskInput original = input();

        var before =
                RiskEngine.compute(original);

        RiskInput changed =
                original.withAnalysisPeriod(
                        new RiskAnalysisPeriod(
                                day(10),
                                day(11)));

        var after =
                RiskEngine.compute(changed);

        assertThat(before.persons().get(0).w02())
                .isEqualByComparingTo("5");

        assertThat(after.persons().get(0).w02())
                .isEqualByComparingTo("2");

        assertThat(before.persons().get(0).w04())
                .isEqualByComparingTo("80");

        assertThat(after.persons().get(0).w04())
                .isEqualByComparingTo("200");

        assertThat(after.scoreBasis().loadPoints())
                .isGreaterThan(
                        before.scoreBasis().loadPoints());

        assertThat(after.scoreBasis().total())
                .isGreaterThan(
                        before.scoreBasis().total());

        // 일정 지연 및 영향도 계산 기준은 변하지 않는다.
        assertThat(after.tasks())
                .isEqualTo(before.tasks());

        assertThat(after.projectExpectedEnd())
                .isEqualTo(before.projectExpectedEnd());

        // 기존 입력은 변경되지 않는다.
        assertThat(original.analysisPeriod().workdayCount(BASE_DATE))
                .isEqualTo(5);

        assertThat(changed.analysisPeriod().workdayCount(BASE_DATE))
                .isEqualTo(2);
    }

    private static RiskInput input() {

        List<TaskInput> tasks = List.of(
                new TaskInput(
                        1L,
                        1L,
                        11L,
                        day(10),
                        day(11),
                        new BigDecimal("4"),
                        0,
                        false));

        ApprovedPlan plan =
                new ApprovedPlan(
                        1,
                        day(18),
                        1,
                        1,
                        0);

        return new RiskInput(
                1L,
                day(18),
                BASE_DATE,
                tasks,
                tasks,
                List.of(),
                List.of(),
                plan);
    }

    private static LocalDate day(
            final int day) {

        return LocalDate.of(2026, 12, day);
    }
}