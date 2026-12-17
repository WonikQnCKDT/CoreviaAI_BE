package org.wonik.coreviaai_be.domain.management.worklog.dto.request;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/** 업무일지 AI 요약 요청(FR-PSN-04). 기간은 [from, to] 양끝 포함이며 366일 이내다. */
public record WorklogSummaryRequest(@NotNull LocalDate from, @NotNull LocalDate to) {

	public static final long MAX_RANGE_DAYS = 366;

	@AssertTrue(message = "기간은 시작일이 종료일보다 늦지 않고 366일 이내여야 합니다.")
	public boolean isRangeValid() {
		if (from == null || to == null) {
			return true;
		}
		final long days = ChronoUnit.DAYS.between(from, to);
		return days >= 0 && days < MAX_RANGE_DAYS;
	}
}
