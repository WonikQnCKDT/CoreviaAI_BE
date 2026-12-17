package org.wonik.coreviaai_be.domain.feature.projectcalendar.dto.response;

import java.time.Instant;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.result.ProjectCalendarItem;

public record ProjectCalendarItemResponse(
	String source,
	long id,
	String title,
	Instant startAt,
	Instant endAt,
	boolean allDay
) {

	public static ProjectCalendarItemResponse from(final ProjectCalendarItem item) {
		return new ProjectCalendarItemResponse(
			item.source(), item.id(), item.title(), item.startAt(), item.endAt(), item.allDay());
	}

	public static List<ProjectCalendarItemResponse> fromAll(final List<ProjectCalendarItem> items) {
		return items.stream().map(ProjectCalendarItemResponse::from).toList();
	}
}
