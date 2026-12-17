package org.wonik.coreviaai_be.domain.feature.meeting.repository;

/** 액션아이템이 속한 회의. 누락 의심 목록이 회의 화면으로 이동할 때 쓴다. */
public record ActionItemMeetingRef(Long id, Long meetingId) {
}
