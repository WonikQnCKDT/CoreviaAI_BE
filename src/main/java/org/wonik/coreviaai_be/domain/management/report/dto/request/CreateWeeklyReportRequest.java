package org.wonik.coreviaai_be.domain.management.report.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

/** 주간 리포트 초안을 만들 기간. 종료일을 포함한 길이는 31일 이내다. */
public record CreateWeeklyReportRequest(
	@NotNull LocalDate startDate,
	@NotNull LocalDate endDate
) {
}
