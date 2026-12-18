package org.wonik.coreviaai_be.domain.feature.meeting.service.result;

import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.MeetingItemSource;

public record MeetingDecisionResult(Long id, String content, int sortOrder, MeetingItemSource source) {
}
