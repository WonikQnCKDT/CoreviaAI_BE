package org.wonik.coreviaai_be.domain.feature.meeting.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.meeting.dto.request.MeetingAiDraftRequest;
import org.wonik.coreviaai_be.domain.feature.meeting.dto.response.MeetingAiDraftResponse;
import org.wonik.coreviaai_be.domain.feature.meeting.service.MeetingAiDraftService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/projects/{projectId}/meetings/ai-draft")
@RequiredArgsConstructor
public class MeetingAiDraftController {

	private final MeetingAiDraftService meetingAiDraftService;

	/** 회의 텍스트를 AI로 정리한다(FR-DOC-02). 회의록은 저장되지 않으며 결과는 AI 초안(ai_drafts)으로만 남는다. */
	@PostMapping
	public ApiResponse<MeetingAiDraftResponse> generate(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final MeetingAiDraftRequest request
	) {
		final MeetingAiDraftService.Result result = meetingAiDraftService.generate(actor, projectId,
			request.title(), request.heldAt(), request.meetingText());
		return ApiResponse.success(MeetingAiDraftResponse.from(result.aiDraftId(), result.summary()));
	}
}
