package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;

class RiskSupportSimulationTest {

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Test
    void 지원_공수만_지정하여_위험_감소량을_계산한다() {

        RiskInput original = input();

        var evaluation =
                RiskSimulationEngine.evaluate(
                        original,
                        List.of(
                                support(
                                        Set.of(12L),
                                        new BigDecimal("2"),
                                        day(10))));

        // 개선 전에는 지원 공수를 적용하지 않는다.
        assertThat(evaluation.before())
                .isEqualTo(
                        RiskEngine.compute(original));

        var beforeTask =
                evaluation.before().tasks().get(0);

        var afterTask =
                evaluation.after().tasks().get(0);

        // 기존 예상 공수 유지
        assertThat(afterTask.delay().d07())
                .isEqualByComparingTo("4");

        // 지원 공수 반영
        assertThat(beforeTask.delay().d08())
                .isEqualByComparingTo("2");

        assertThat(afterTask.delay().d08())
                .isEqualByComparingTo("4");

        // 공수 부족량 해소
        assertThat(afterTask.delay().d09())
                .isEqualByComparingTo("0");

        // 예상 완료일 단축
        assertThat(beforeTask.impact().i02())
                .isEqualTo(day(15));

        assertThat(afterTask.impact().i02())
                .isEqualTo(day(11));

        // 종합 위험 점수 감소
        assertThat(evaluation.riskReduction())
                .isPositive();

        assertThat(evaluation.riskReduction())
                .isEqualByComparingTo(
                        evaluation.before()
                                .scoreBasis()
                                .total()
                                .subtract(
                                        evaluation.after()
                                                .scoreBasis()
                                                .total()));

        // 원래 담당자와 예상 공수 유지
        assertThat(
                evaluation.changedInput()
                        .projectTasks()
                        .get(0)
                        .assigneeIds())
                .containsExactly(11L);

        assertThat(
                original.projectTasks()
                        .get(0)
                        .estimatedMd())
                .isEqualByComparingTo("4");
    }

    @Test
    void 지원_공수와_예상_공수_변경을_함께_적용한다() {

        Change effortChange =
                new Change(
                        ChangeType.ESTIMATED_MD,
                        1L,
                        null,
                        new BigDecimal("3"),
                        null,
                        null,
                        null,
                        null,
                        null);

        Change supportChange =
                support(
                        Set.of(12L),
                        new BigDecimal("2"),
                        day(10));

        var evaluation =
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(
                                supportChange,
                                effortChange));

        var afterTask =
                evaluation.after().tasks().get(0);

        // 일반 변경 적용 후 지원 공수를 계산한다.
        assertThat(afterTask.delay().d07())
                .isEqualByComparingTo("3");

        // D07(3MD) - D08(4MD) = -1MD
        // 음수는 여유 공수를 의미한다.
        assertThat(afterTask.delay().d09())
                .isEqualByComparingTo("-1");

        assertThat(evaluation.riskReduction())
                .isPositive();
    }

    @Test
    void 지원_담당자를_여러_명_입력하면_거부한다() {

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(
                                support(
                                        Set.of(11L, 12L),
                                        BigDecimal.ONE,
                                        day(10)))))

                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 기준_분석에_없는_지원_인력은_거부한다() {

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(
                                support(
                                        Set.of(999L),
                                        BigDecimal.ONE,
                                        day(10)))))

                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 분석_기간을_초과하는_지원은_거부한다() {

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(
                                support(
                                        Set.of(12L),
                                        new BigDecimal("3"),
                                        day(10)))))

                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 기존_담당자를_지원_담당자로_중복_지정할_수_없다() {

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(
                                support(
                                        Set.of(11L),
                                        BigDecimal.ONE,
                                        day(10)))))

                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    @Test
    void 지원_시작일이_없으면_거부한다() {

        assertThatThrownBy(() ->
                RiskSimulationEngine.evaluate(
                        input(),
                        List.of(
                                support(
                                        Set.of(12L),
                                        BigDecimal.ONE,
                                        null))))

                .isInstanceOf(
                        IllegalArgumentException.class);
    }

    private static Change support(
            Set<Long> assigneeIds,
            BigDecimal md,
            LocalDate startDate) {

        return new Change(
                ChangeType.SUPPORT,
                1L,
                assigneeIds,
                md,
                startDate,
                null,
                null,
                null,
                null);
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