package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

class OverloadPeriodIndicatorsTest {

	private static final LocalDate BASE = day(9);
	private static final long ASSIGNEE = 11L;

	@Test
	void customFiveWorkdaysMatchesExistingOfficialCalculation() {
		var tasks = tasks();
		var official = OverloadIndicators.compute(ASSIGNEE, BASE, tasks);
		var selected = OverloadIndicators.computeForPeriod(ASSIGNEE, BASE, tasks, day(10), day(16));

		assertThat(selected).isEqualTo(official);
		assertThat(selected.w01()).isEqualByComparingTo("8");
		assertThat(selected.w02()).isEqualByComparingTo("5");
		assertThat(selected.w03()).isEqualByComparingTo("3");
		assertThat(selected.w04()).isEqualByComparingTo("160");
	}

	@Test
	void laterPeriodDoesNotMoveOverdueEffortIntoEveryWindow() {
		var selected = OverloadIndicators.computeForPeriod(ASSIGNEE, BASE, tasks(), day(17), day(18));
		assertThat(selected.w01()).isEqualByComparingTo("2");
		assertThat(selected.w02()).isEqualByComparingTo("2");
		assertThat(selected.w04()).isEqualByComparingTo("100");
	}

	@Test
	void pastAndWeekendDaysDoNotAddCapacityOrRemainingDemand() {
		assertThat(OverloadIndicators.analysisDays(BASE, day(7), day(13))).containsExactly(day(10), day(11));
		var partialWeek = OverloadIndicators.computeForPeriod(ASSIGNEE, BASE, tasks(), day(7), day(13));
		assertThat(partialWeek.w01()).isEqualByComparingTo("5");
		assertThat(partialWeek.w02()).isEqualByComparingTo("2");

		var past = OverloadIndicators.computeForPeriod(ASSIGNEE, BASE, tasks(), day(1), day(8));
		assertThat(past.w01()).isEqualByComparingTo("0");
		assertThat(past.w02()).isEqualByComparingTo("0");
		assertThat(past.w04()).isNull();

		assertThat(OverloadIndicators.analysisDays(BASE, day(12), day(13))).isEmpty();
	}

	@Test
	void sharesEffortForMultipleAssigneesAndIgnoresCompletedWork() {
		var tasks = List.of(
			new TaskInput(10L, 1L, Set.of(ASSIGNEE, 12L), day(10), day(11),
				new BigDecimal("8"), 50, false),
			new TaskInput(11L, 2L, Set.of(ASSIGNEE), day(10), day(11),
				new BigDecimal("8"), 100, true));
		var person = OverloadIndicators.computeForPeriod(ASSIGNEE, BASE, tasks, day(10), day(11));
		assertThat(person.w01()).isEqualByComparingTo("2");
		assertThat(person.w02()).isEqualByComparingTo("2");
		assertThat(person.w03()).isEqualByComparingTo("0");
	}

	private static List<TaskInput> tasks() {
		return List.of(
			new TaskInput(1L, 1L, ASSIGNEE, day(7), day(11), new BigDecimal("4"), 0, false),
			new TaskInput(2L, 2L, ASSIGNEE, day(14), day(18), new BigDecimal("5"), 0, false),
			new TaskInput(3L, 1L, ASSIGNEE, day(7), day(8), BigDecimal.ONE, 0, false));
	}

	private static LocalDate day(final int day) {
		return LocalDate.of(2026, 12, day);
	}
}
