package org.wonik.coreviaai_be.domain.management.risk.service;

import java.time.Instant;

/** Operational thresholds managed by system administrators. */
public record OperationalRiskSettings(
	int bottleneckWipThreshold,
	int workloadSharePercent,
	int inactiveProjectDays,
	int inactiveGraceDays,
	Instant updatedAt,
	Long updatedBy
) {
	public static OperationalRiskSettings defaults() {
		return new OperationalRiskSettings(4, 40, 90, 30, null, null);
	}
}
