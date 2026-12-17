package org.wonik.coreviaai_be.domain.feature.meeting.dto.request;

import org.wonik.coreviaai_be.domain.feature.meeting.entity.MeetingAttendee;
import org.wonik.coreviaai_be.domain.feature.meeting.service.command.MeetingAttendeeCommand;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record MeetingAttendeeRequest(
	@Positive Long userId,
	@Size(max = MeetingAttendee.EXTERNAL_NAME_MAX_LENGTH) String externalName
) {
	public MeetingAttendeeCommand toCommand() {
		return new MeetingAttendeeCommand(userId, externalName);
	}
}
