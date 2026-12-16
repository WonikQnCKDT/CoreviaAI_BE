package org.wonik.coreviaai_be.domain.feature.meeting.dto.response;

import java.time.LocalDate;
import java.util.List;

import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;

/** 회의록 AI 초안. 회의록으로 저장되지 않으며 사용자가 확인·수정한 뒤 회의록 작성 API로 저장한다(NFR-08). */
public record MeetingAiDraftResponse(
	Long aiDraftId,
	String summary,
	List<String> decisions,
	List<ActionItemResponse> actionItems,
	List<String> warnings
) {

	public static MeetingAiDraftResponse from(final Long aiDraftId, final AiMeetingSummaryResult result) {
		return new MeetingAiDraftResponse(aiDraftId, result.summary(), result.decisions(),
			result.actionItems().stream().map(ActionItemResponse::from).toList(), result.warnings());
	}

	public record ActionItemResponse(String content, Long assigneeUserId, LocalDate dueDate) {

		static ActionItemResponse from(final AiMeetingActionItem item) {
			return new ActionItemResponse(item.content(), item.assigneeUserId(), item.dueDate());
		}
	}
}
