package org.wonik.coreviaai_be.domain.feature.projectcalendar.service.result;

import java.time.Instant;

/** 캘린더에 함께 보이는 항목. source는 EVENT(직접 등록) 또는 TASK(업무 일정)다. */
public record ProjectCalendarItem(
	String source,
	long id,
	String title,
	Instant startAt,
	Instant endAt,
	boolean allDay
) {
}
