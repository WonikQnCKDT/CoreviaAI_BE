package org.wonik.aiserver.domain.worklog.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public record WorklogSummaryRequest(LocalDate from, LocalDate to, List<Entry> entries) {

	public WorklogSummaryRequest {
		if (from == null || to == null || entries == null || entries.stream().anyMatch(Objects::isNull)) {
			throw new IllegalArgumentException("Worklog summary date range and entries are required");
		}
		entries = List.copyOf(entries);
	}

	public record Entry(Long id, LocalDate date, String markdown) {
		@Override
		public String toString() {
			return "Entry[id=" + id + ", date=" + date + "]";
		}
	}
}
