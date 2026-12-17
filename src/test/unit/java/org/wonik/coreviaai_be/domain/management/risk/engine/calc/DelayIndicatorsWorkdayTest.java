package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

/** D11(마감 경과일)은 주말을 세지 않는 영업일 기준이다 (PDF 01 2쪽). */
class DelayIndicatorsWorkdayTest {

    private static final LocalDate DUE = LocalDate.of(2026, 12, 11); // 금요일

    @Test
    void 금요일_마감_후_주말에는_D11이_0이다() {
        assertThat(d11(LocalDate.of(2026, 12, 12))).isZero(); // 토요일
        assertThat(d11(LocalDate.of(2026, 12, 13))).isZero(); // 일요일
    }

    @Test
    void 월요일에_D11은_영업일_1이다() {
        assertThat(d11(LocalDate.of(2026, 12, 14))).isEqualTo(1);
    }

    @Test
    void 마감_당일과_마감_전은_0이다() {
        assertThat(d11(DUE)).isZero();
        assertThat(d11(LocalDate.of(2026, 12, 10))).isZero();
    }

    private static int d11(final LocalDate baseDate) {
        TaskInput task = new TaskInput(1L, 1L, 1L, LocalDate.of(2026, 12, 7), DUE, new BigDecimal("2"), 50, false);
        return DelayIndicators.compute(task, baseDate, List.of(task)).d11();
    }
}
