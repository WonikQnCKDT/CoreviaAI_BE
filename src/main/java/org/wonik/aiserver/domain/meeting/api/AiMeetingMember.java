package org.wonik.aiserver.domain.meeting.api;

/**
 * 담당자 후보 멤버(members) AI는 이 목록에 있는 사람만 담당자로 제안가능함. userId는 업무 모듈의 사용자 ID임.
 */
public record AiMeetingMember(Long userId, String name) {
}
