package org.wonik.coreviaai_be.domain.personal.schedule.dto.request;

import java.time.Instant;
import java.util.UUID;

import org.wonik.coreviaai_be.domain.personal.schedule.entity.PersonalEvent;
import org.wonik.coreviaai_be.domain.personal.schedule.service.command.ScheduleCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 일정 등록 요청. requestId는 같은 등록의 재전송을 식별하는 클라이언트 생성 UUID이며 필수다.
 * 수정(PATCH)에는 쓰지 않는다.
 */
public record CreateScheduleRequest(
	@NotNull UUID requestId,
	@NotBlank @Size(max = PersonalEvent.TITLE_MAX_LENGTH) @Pattern(regexp = "[^\\p{Cntrl}]*") String title,
	@NotNull Instant startAt,
	@NotNull Instant endAt,
	/** 생략하면 종일이 아니다. 래퍼 타입으로 받아야 생략(null)을 허용한다. */
	Boolean allDay,
	@Size(max = PersonalEvent.MEMO_MAX_LENGTH) String memo) {

	public ScheduleCommand toCommand() {
		return new ScheduleCommand(title.strip(), startAt, endAt, Boolean.TRUE.equals(allDay), memo);
	}

	@Override
	public String toString() {
		return "CreateScheduleRequest[redacted]";
	}
}
