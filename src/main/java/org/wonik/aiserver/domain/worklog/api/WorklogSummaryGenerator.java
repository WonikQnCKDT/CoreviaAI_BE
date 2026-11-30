package org.wonik.aiserver.domain.worklog.api;

import java.time.Duration;

public interface WorklogSummaryGenerator {

	/** Model implementations must respect the remaining time budget. */
	WorklogSummaryResult generate(WorklogSummaryRequest request, Duration remaining);
}
