package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.SupportAllocation;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;

class RiskSupportEngineTest {

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Test
    void 지원_공수는_일정_지연과_과부하와_일정_영향도에_반영된다() {

        RiskInput input = input();

        var before =
                RiskEngine.compute(input);

        var after =
                RiskEngine.compute(
                        input,
                        List.of(
                                new SupportAllocation(
                                        1L,
                                        12L,
                                        day(10),
                                        new BigDecimal("2"))));

        var beforeTask =
                before.tasks().get(0);

        var afterTask =
                after.tasks().get(0);

        // 전체 잔여 예상 공수 유지
        assertThat(beforeTask.delay().d07())
                .isEqualByComparingTo("4");

        assertThat(afterTask.delay().d07())
                .isEqualByComparingTo("4");

        // 추가 지원으로 가용 공수 증가
        assertThat(beforeTask.delay().d08())
                .isEqualByComparingTo("2");

        assertThat(afterTask.delay().d08())
                .isEqualByComparingTo("4");

        // 공수 부족량 감소
        assertThat(beforeTask.delay().d09())
                .isEqualByComparingTo("2");

        assertThat(afterTask.delay().d09())
                .isEqualByComparingTo("0");

        assertThat(beforeTask.delayJudgment())
                .isEqualTo(
                        DelayJudgment.DELAY_RISK);

        assertThat(afterTask.delayJudgment())
                .isNotEqualTo(
                        DelayJudgment.DELAY_RISK);

        // W01 공수 분담
        var primary =
                after.persons()
                        .stream()
                        .filter(person ->
                                person.personId() == 11L)
                        .findFirst()
                        .orElseThrow();

        var supporter =
                after.persons()
                        .stream()
                        .filter(person ->
                                person.personId() == 12L)
                        .findFirst()
                        .orElseThrow();

        assertThat(primary.w01())
                .isEqualByComparingTo("2");

        assertThat(supporter.w01())
                .isEqualByComparingTo("2");

        // 지원 공수와 기존 담당자 공수의 합계는 4MD
        assertThat(
                primary.w01()
                        .add(supporter.w01()))
                .isEqualByComparingTo("4");

        // I02 업무 예상 완료일 단축
        assertThat(beforeTask.impact().i02())
                .isEqualTo(day(15));

        assertThat(afterTask.impact().i02())
                .isEqualTo(day(11));

        // 종합 위험 점수 감소
        assertThat(after.scoreBasis().total())
                .isLessThan(
                        before.scoreBasis().total());

        // 원본 데이터는 변경하지 않는다.
        assertThat(
                input.projectTasks()
                        .get(0)
                        .estimatedMd())
                .isEqualByComparingTo("4");
    }

    @Test
    void 지원_조건이_없으면_기존_분석과_동일하다() {

        RiskInput input = input();

        assertThat(
                RiskEngine.compute(
                        input,
                        List.of()))
                .isEqualTo(
                        RiskEngine.compute(input));
    }

    @Test
    void 지원_담당자가_예상_일정상_작업_중이면_거부한다() {

        var target =
                new TaskInput(
                        1L,
                        1L,
                        11L,
                        day(14),
                        day(16),
                        new BigDecimal("4"),
                        0,
                        false);

        /*
         * 계획은 12/10에 끝나지만
         * 잔여 공수가 4MD이므로 예상 완료는 12/15이다.
         */
        var supporterTask =
                new TaskInput(
                        2L,
                        1L,
                        12L,
                        day(10),
                        day(10),
                        new BigDecimal("4"),
                        0,
                        false);

        var tasks =
                List.of(target, supporterTask);

        var input =
                new RiskInput(
                        1L,
                        day(18),
                        BASE,
                        tasks,
                        tasks,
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

        assertThatThrownBy(() ->
                RiskEngine.compute(
                        input,
                        List.of(
                                new SupportAllocation(
                                        1L,
                                        12L,
                                        day(14),
                                        BigDecimal.ONE))))
                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    private static RiskInput input() {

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
                List.of(target, supporterTask);

        return new RiskInput(
                1L,
                day(18),
                BASE,
                tasks,
                tasks,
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