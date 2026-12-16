package org.wonik.coreviaai_be.domain.management.missingtask.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BusinessDayGapTest {

	@Test
	@DisplayName("금요일에서 다음 수요일은 월·화·수 3영업일이라 기준에 닿는다")
	void fridayToNextWednesdayIsThreeWeekdays() {
		final LocalDate friday = LocalDate.of(2026, 12, 4);
		final LocalDate wednesday = LocalDate.of(2026, 12, 9);

		assertThat(BusinessDayGap.elapsedWeekdays(friday, wednesday)).isEqualTo(3);
		assertThat(BusinessDayGap.elapsedWeekdays(friday, wednesday) >= MissingTaskRules.STALE_WEEKDAYS).isTrue();
	}

	@Test
	@DisplayName("목요일에서 금요일은 1영업일이라 3영업일 기준에 닿지 않는다")
	void thursdayToFridayIsOneWeekday() {
		final LocalDate thursday = LocalDate.of(2026, 12, 3);
		final LocalDate friday = LocalDate.of(2026, 12, 4);

		assertThat(BusinessDayGap.elapsedWeekdays(thursday, friday)).isEqualTo(1);
		assertThat(BusinessDayGap.elapsedWeekdays(thursday, friday) >= MissingTaskRules.STALE_WEEKDAYS).isFalse();
	}
}
