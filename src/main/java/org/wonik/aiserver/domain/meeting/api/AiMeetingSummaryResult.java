package org.wonik.aiserver.domain.meeting.api;

import java.util.List;

/**
 * 회의록 정리 결과. 'AI 초안'이므로 제안만 제공, 최종적으로 사용자가 확인·수정해 승인한 후에만 저장(NFR-08).
 * aiserver가 길이·개수·담당자 규칙을 검증한 결과지만, 업무 모듈은 저장 시점에 다시 검증한다.
 * warnings는 사용자가 확인해야 할 점(예: 담당자를 알 수 없는 항목)
 */
public record AiMeetingSummaryResult(
	String summary,
	List<String> decisions,
	List<AiMeetingActionItem> actionItems,
	List<String> warnings
) {
}