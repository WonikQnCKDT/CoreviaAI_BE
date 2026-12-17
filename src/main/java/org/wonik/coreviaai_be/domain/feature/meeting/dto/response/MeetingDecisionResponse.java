package org.wonik.coreviaai_be.domain.feature.meeting.dto.response;

import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.MeetingItemSource;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDecisionResult;

public record MeetingDecisionResponse(Long id, String content, int sortOrder, MeetingItemSource source) {
	public static MeetingDecisionResponse from(final MeetingDecisionResult result) {
		return new MeetingDecisionResponse(result.id(), result.content(), result.sortOrder(), result.source());
	}
}
