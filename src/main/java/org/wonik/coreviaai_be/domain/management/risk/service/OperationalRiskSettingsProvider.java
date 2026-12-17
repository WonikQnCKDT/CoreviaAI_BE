package org.wonik.coreviaai_be.domain.management.risk.service;

/** Shared read contract for risk calculation and project lifecycle jobs. */
public interface OperationalRiskSettingsProvider {
	OperationalRiskSettings current();

	default int inactiveProjectDays() { return current().inactiveProjectDays(); }
	default int inactiveGraceDays() { return current().inactiveGraceDays(); }
	default int workloadSharePercent() { return current().workloadSharePercent(); }
	default int bottleneckWipThreshold() { return current().bottleneckWipThreshold(); }
}
