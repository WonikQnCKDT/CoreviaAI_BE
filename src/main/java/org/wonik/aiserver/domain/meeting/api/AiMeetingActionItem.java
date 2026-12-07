package org.wonik.aiserver.domain.meeting.api;

import java.time.LocalDate;

/**
 * 제안 액션아이템. assigneeUserId는 요청한 members 중 한 명이며, 회의 텍스트에서 알 수 없으면 null이다.
 * dueDate도 텍스트에 근거가 없으면 null이다(AI가 날짜를 지어내지 않는다).
 */
public record AiMeetingActionItem(String content, Long assigneeUserId, LocalDate dueDate) {
}
