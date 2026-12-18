package org.wonik.coreviaai_be.domain.feature.meeting.dto.request;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.meeting.entity.Meeting;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 회의록 AI 정리 요청(FR-DOC-02). 회의록 텍스트만 받고 저장하지 않는다. */
public record MeetingAiDraftRequest(
	@NotBlank @Size(max = Meeting.TITLE_MAX_LENGTH) String title,
	@NotNull Instant heldAt,
	@NotBlank @Size(max = Meeting.CONTENT_MAX_LENGTH) String meetingText
) {

	@Override
	public String toString() {
		return "MeetingAiDraftRequest[redacted]";
	}
}
