package org.wonik.coreviaai_be.domain.management.report.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * 주간 리포트(FR-RPT-01). 수치는 서버 집계이고, draftText·requests는 AI 초안이다.
 * AI를 쓰지 못하면 draftText는 null이고 requests는 수치로 만든 짧은 문장이다.
 */
public record WeeklyReportResponse(
	LocalDate startDate,
	LocalDate endDate,
	int progress,
	String phaseName,
	List<TaskLine> doneThisWeek,
	List<TaskLine> inProgressThisWeek,
	List<TaskLine> nextWeek,
	List<MilestoneLine> milestones,
	List<IssueLine> issues,
	int delayCount,
	int bottleneckCount,
	int overloadCount,
	int worklogCount,
	String draftText,
	List<String> requests
) {
	public record TaskLine(long id, String name, int progress, String status, LocalDate endDate) {
	}

	public record MilestoneLine(long id, String name, LocalDate date) {
	}

	public record IssueLine(long id, String title, String severity, String status) {
	}
}
