package org.wonik.coreviaai_be.domain.management.risk.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge.Judgment;
import org.wonik.coreviaai_be.domain.management.risk.service.result.OverloadView.DepartmentLoad;
import org.wonik.coreviaai_be.domain.management.risk.service.result.OverloadView.Scope;

/** 현재 업무 데이터의 기간별 과부하 전망. 공식 스냅샷과 별도이며 저장하지 않는다. */
public record OverloadPeriodResponse(
	Long projectId,
	Scope scope,
	LocalDate baseDate,
	Instant calculatedAt,
	LocalDate startDate,
	LocalDate endDate,
	LocalDate effectiveStartDate,
	LocalDate effectiveEndDate,
	int workdays,
	Status status,
	int thresholdPercent,
	Integer assigneeCount,
	Integer overloadedCount,
	List<Assignee> assignees,
	List<DepartmentLoad> departments
) {
	public enum Status {
		READY, NO_REMAINING_WORKDAYS, NO_INPUT
	}

	public record Assignee(Long userId, String name, BigDecimal requiredMd, BigDecimal availableMd,
		BigDecimal excessMd, BigDecimal loadPct, Judgment judgment) {
	}
}
