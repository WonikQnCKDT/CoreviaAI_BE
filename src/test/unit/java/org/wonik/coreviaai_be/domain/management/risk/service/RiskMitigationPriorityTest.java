package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;

class RiskMitigationPriorityTest {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    @Test
    void delayOrdersOverdueThenCapacityRiskThenBehind() {

        var tasks = List.of(
                task(1, DelayJudgment.PROGRESS_BEHIND,
                        "-20", "80", 0, 0, ImpactStatus.NONE, 0, 0),

                task(2, DelayJudgment.DELAY_RISK,
                        "-50", "200", 2, 0, ImpactStatus.NONE, 0, 0),

                task(3, DelayJudgment.DELAY_OCCURRED,
                        "-30", null, 1, 3, ImpactStatus.NONE, 0, 0),

                task(4, DelayJudgment.DELAY_RISK,
                        "-10", null, 1, 0, ImpactStatus.NONE, 0, 0),

                task(5, DelayJudgment.DELAY_OCCURRED,
                        "-20", null, 1, 7, ImpactStatus.NONE, 0, 0),

                task(6, DelayJudgment.NORMAL,
                        "0", "50", 0, 0, ImpactStatus.NONE, 0, 0),

                task(7, DelayJudgment.DELAY_RISK,
                        "-50", "200", 3, 0, ImpactStatus.NONE, 0, 0),

                task(8, DelayJudgment.PROGRESS_BEHIND,
                        "-30", "90", 0, 0, ImpactStatus.NONE, 0, 0)
        );

        assertThat(RiskMitigationPriority.delay(tasks))
                .extracting(RiskTaskDetailResponse::taskId)
                .containsExactly(5L, 3L, 4L, 7L, 2L, 8L, 1L);
    }

    @Test
    void overloadOrdersZeroCapacityThenRateThenExcess() {

        var persons = List.of(
                new PersonLoadResult(
                        1, bd("8"), bd("5"), bd("3"), bd("160"),
                        OverloadJudge.Judgment.OVERLOAD_RISK),

                new PersonLoadResult(
                        2, bd("2"), ZERO, bd("2"), null,
                        OverloadJudge.Judgment.OVERLOAD_RISK),

                new PersonLoadResult(
                        3, bd("4"), bd("2"), bd("2"), bd("200"),
                        OverloadJudge.Judgment.OVERLOAD_RISK),

                new PersonLoadResult(
                        4, bd("4"), bd("5"), bd("-1"), bd("80"),
                        OverloadJudge.Judgment.NORMAL),

                new PersonLoadResult(
                        5, bd("6"), bd("3"), bd("3"), bd("200"),
                        OverloadJudge.Judgment.OVERLOAD_RISK)
        );

        assertThat(RiskMitigationPriority.overload(persons))
                .extracting(PersonLoadResult::personId)
                .containsExactly(2L, 5L, 3L, 1L);
    }

    @Test
    void impactOrdersScopeThenAdditionalDelayAndExcludesCompleted() {

        var tasks = List.of(
                task(1, DelayJudgment.NORMAL,
                        "0", "90", 0, 0,
                        ImpactStatus.PROJECT_END, 3, 0),

                task(2, DelayJudgment.DELAY_RISK,
                        "-10", "150", 1, 0,
                        ImpactStatus.PROJECT_END, 1, 2),

                task(3, DelayJudgment.DELAY_RISK,
                        "-10", "150", 1, 0,
                        ImpactStatus.MILESTONE, 0, 2),

                task(4, DelayJudgment.DELAY_RISK,
                        "-10", "150", 1, 0,
                        ImpactStatus.SUCCESSOR, 0, 2),

                task(5, DelayJudgment.COMPLETED,
                        "0", "0", 0, 0,
                        ImpactStatus.PROJECT_END, 4, 0),

                task(6, DelayJudgment.DELAY_OCCURRED,
                        "-10", null, 1, 1,
                        ImpactStatus.PROJECT_END, 2, 1),

                task(7, DelayJudgment.NORMAL,
                        "0", "90", 0, 0,
                        ImpactStatus.NONE, 0, 0)
        );

        assertThat(RiskMitigationPriority.impact(tasks))
                .extracting(RiskTaskDetailResponse::taskId)
                .containsExactly(6L, 2L, 1L, 3L, 4L);
    }

    private static RiskTaskDetailResponse task(
            long id,
            DelayJudgment delay,
            String gap,
            String rate,
            int shortage,
            int overdue,
            ImpactStatus impact,
            int endDays,
            int extra) {

        return new RiskTaskDetailResponse(
                id,
                delay,
                impact,

                extra > 0
                        ? ImpactCause.SELF_DELAY
                        : ImpactCause.NO_DELAY,

                10,
                5,
                5,
                bd("50"),
                bd(gap),
                ZERO,
                bd("2"),
                rate == null ? ZERO : bd("1"),
                bd(Integer.toString(shortage)),
                rate == null ? null : bd(rate),
                overdue,
                rate == null,

                2,
                LocalDate.of(2026, 12, 21),
                extra,
                0,
                impact == ImpactStatus.SUCCESSOR ? 1 : 0,
                impact == ImpactStatus.MILESTONE ? 1 : 0,
                endDays,
                extra
        );
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}