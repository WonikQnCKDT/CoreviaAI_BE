package org.wonik.coreviaai_be.domain.management.worklog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.worklog.dto.request.WorklogSummaryRequest;

class WorklogSummaryRequestTest {

	private static final LocalDate START = LocalDate.of(2026, 11, 1);

	@Test
	void acceptsSameDayAndSpanUpToTheLimitMinusOne() {
		assertThat(new WorklogSummaryRequest(START, START).isRangeValid()).isTrue();
		assertThat(new WorklogSummaryRequest(START, START.plusDays(365)).isRangeValid()).isTrue();
	}

	@Test
	void rejectsSpanOfExactlyTheLimitAndReversedRange() {
		assertThat(new WorklogSummaryRequest(START, START.plusDays(366)).isRangeValid()).isFalse();
		assertThat(new WorklogSummaryRequest(START, START.minusDays(1)).isRangeValid()).isFalse();
	}

	@Test
	void leavesNullDatesToBeReportedByNotNullConstraints() {
		assertThat(new WorklogSummaryRequest(null, START).isRangeValid()).isTrue();
	}
}
