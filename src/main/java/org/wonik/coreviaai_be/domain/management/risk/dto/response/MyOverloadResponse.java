package org.wonik.coreviaai_be.domain.management.risk.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge.Judgment;

/** 세션 본인의 기간별 잔여 업무량 전망. 다른 사람의 값은 제공하지 않는다. */
public record MyOverloadResponse(
	LocalDate baseDate, Instant calculatedAt, LocalDate startDate, LocalDate endDate,
	LocalDate effectiveStartDate, LocalDate effectiveEndDate, int workdays,
	OverloadPeriodResponse.Status status, int thresholdPercent,
	BigDecimal requiredMd, BigDecimal availableMd, BigDecimal excessMd, BigDecimal loadPct,
	Judgment judgment, List<TaskDemand> tasks, boolean hasRestrictedTasks
) {
	public record TaskDemand(Long projectId, Long taskId, BigDecimal requiredMd) {
	}
}
