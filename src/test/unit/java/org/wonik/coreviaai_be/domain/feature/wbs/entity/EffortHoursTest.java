package org.wonik.coreviaai_be.domain.feature.wbs.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.Test;

class EffortHoursTest {

	@Test
	void roundsUpAtTheInputBoundaryOnly() {
		String[][] cases = {
			{"0.00001", "0.1"}, {"0.8", "0.1"}, {"0.800001", "0.2"},
			{"1", "0.2"}, {"5.111554", "0.7"}, {"8", "1.0"},
			{"10", "1.3"}, {"8.00001", "1.1"}, {"40.892432", "5.2"}, {"799999.2", "99999.9"}
		};
		for (String[] item : cases) {
			assertThat(EffortHours.toMd(new BigDecimal(item[0]))).isEqualByComparingTo(item[1]);
		}
	}

	@Test
	void taskDetailsKeepsRawHoursAndLegacyMd() {
		var day = LocalDate.of(2026, 12, 1);
		var hours = new TaskDetails("업무", null, Set.of(), day, day, null, new BigDecimal("5.111554"));
		assertThat(hours.estimatedEffort()).isEqualByComparingTo("0.7");
		assertThat(hours.estimatedHours()).isEqualByComparingTo("5.111554");
		var legacy = new TaskDetails("업무", null, Set.of(), day, day, new BigDecimal("3.5"));
		assertThat(legacy.estimatedHours()).isNull();
		assertThat(legacy.estimatedEffort()).isEqualByComparingTo("3.5");
	}

	@Test
	void convertsDraftHoursOnlyOnceAndPreservesUnspecifiedEffort() {
		var day = LocalDate.of(2026, 12, 1);
		var task = TaskDetails.fromHours("초안", null, 2L, day, day, BigDecimal.TEN);
		assertThat(task.estimatedEffort()).isEqualByComparingTo("1.3");
		assertThat(task.estimatedHours()).isEqualByComparingTo("10");
		assertThat(task.assigneeUserIds()).containsExactly(2L);
		assertThat(TaskDetails.fromHours("미정", null, null, day, day, null).estimatedEffort()).isNull();
		assertThat(EffortHours.suggestedHours(null)).isNull();
		assertThat(EffortHours.suggestedHours(new BigDecimal("2.5"))).isEqualByComparingTo("20");
	}

	@Test
	void refusesInvalidHours() {
		for (String value : new String[]{"0", "-0.1", "799999.21", "0.0000000000000000000000000000001"}) {
			assertThatIllegalArgumentException().isThrownBy(() -> EffortHours.toMd(new BigDecimal(value)));
		}
	}
}
