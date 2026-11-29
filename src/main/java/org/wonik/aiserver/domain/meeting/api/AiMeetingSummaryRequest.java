package org.wonik.aiserver.domain.meeting.api;

import java.time.LocalDate;
import java.util.List;

/**
 * 회의록 정리 요청(FR-DOC-02). 업무 모듈이 권한을 확인한 뒤 회의 텍스트와 담당자 후보만 넣는다.
 * heldDate는 "다음 주 금요일" 같은 상대 기한을 날짜로 바꿀 때 기준이 되며, 모르면 null이다.
 * members가 비어 있으면 담당자는 제안하지 않는다.
 */
public record AiMeetingSummaryRequest(
	Long projectId,
	String title,
	LocalDate heldDate,
	String meetingText,
	List<AiMeetingMember> members
) {
}