package org.wonik.coreviaai_be.domain.feature.projectcalendar.dto.request;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.projectcalendar.entity.ProjectCalendarEvent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 프로젝트 일정 등록. 상세 필드와 수정·삭제는 권한 정책 확정 전까지 받지 않는다. */
public record ProjectCalendarEventRequest(
	@NotBlank @Size(max = ProjectCalendarEvent.TITLE_MAX_LENGTH) @Pattern(regexp = "[^\\p{Cntrl}]*") String title,
	@NotNull Instant startAt,
	@NotNull Instant endAt,
	Boolean allDay
) {

	public String normalizedTitle() {
		return title.strip();
	}

	public boolean allDayOrFalse() {
		return Boolean.TRUE.equals(allDay);
	}

	@Override
	public String toString() {
		return "ProjectCalendarEventRequest[redacted]";
	}
}
