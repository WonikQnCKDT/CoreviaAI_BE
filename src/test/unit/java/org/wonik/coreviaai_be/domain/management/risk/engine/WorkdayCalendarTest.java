package org.wonik.coreviaai_be.domain.management.risk.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.WorkdayCalendar;

class WorkdayCalendarTest {

    @Test
    void 주말은_영업일이_아니다() {
        assertThat(WorkdayCalendar.isWorkday(LocalDate.of(2026, 12, 12))).isFalse();
        assertThat(WorkdayCalendar.isWorkday(LocalDate.of(2026, 12, 11))).isTrue();
    }

    @Test
    void 금요일부터_월요일까지는_영업일_두_개다() {
        assertThat(WorkdayCalendar.countWorkdays(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 14)))
                .isEqualTo(2);
    }

    @Test
    void 시작일이_종료일보다_늦으면_0이다() {
        assertThat(WorkdayCalendar.countWorkdays(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 14)))
                .isZero();
    }

    @Test
    void 시작일을_1번째로_보고_n번째_영업일을_구한다() {
        assertThat(WorkdayCalendar.nthWorkdayFrom(LocalDate.of(2026, 12, 10), 4))
                .isEqualTo(LocalDate.of(2026, 12, 15));
    }

    @Test
    void 영업일_번호는_1_미만이면_실패한다() {
        assertThatThrownBy(() -> WorkdayCalendar.nthWorkdayFrom(LocalDate.of(2026, 12, 10), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
