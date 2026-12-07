package org.wonik.coreviaai_be.domain.assistant.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.assistant.dto.request.AssistantRequest;
import org.wonik.coreviaai_be.domain.assistant.dto.response.AssistantResponse;
import org.wonik.coreviaai_be.domain.assistant.service.AssistantService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** AI 도우미 질문 한 건을 처리한다. 저장하지 않는다. */
@RestController
@RequestMapping("/api/ai/assistant")
@RequiredArgsConstructor
public class AssistantController {

	private final AssistantService assistantService;

	@PostMapping
	public ApiResponse<AssistantResponse> ask(
		final AuditActor actor,
		@Valid @RequestBody final AssistantRequest request
	) {
		return ApiResponse.success(AssistantResponse.from(
			assistantService.ask(actor, request.question(), request.currentNoteId())));
	}
}
