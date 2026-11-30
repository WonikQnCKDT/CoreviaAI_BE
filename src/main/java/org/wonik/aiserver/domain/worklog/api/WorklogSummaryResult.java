package org.wonik.aiserver.domain.worklog.api;

import java.util.List;

public record WorklogSummaryResult(List<Item> completed, List<Item> inProgress, List<Item> issues,
	List<String> warnings) {

	public record Item(String text, List<Long> sourceWorklogIds) { }
}
