package org.wonik.coreviaai_be.domain.management.risk.dto.response;

import java.time.Instant;
import java.time.LocalDate;

/** 동일 스냅샷의 목록/개요용 요약. null인 과부하 인원 수는 조회 제한, 0은 실제 0명이다. */
public record RiskDashboardSummary(
	Long snapshotId, LocalDate baseDate, Instant calculatedAt, String ruleVersion,
	Integer riskScore, int taskCount,
	long delayOccurred, long delayRisk, long progressBehind, long normal, long completed,
	Long overloadedCount,
	long projectEndImpact, long milestoneImpact, long successorImpact,
	LocalDate plannedEnd, LocalDate expectedEnd, int projectDelayDays
) {
}
