package org.wonik.coreviaai_be.domain.ai.assistant.controller;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.wonik.coreviaai_be.domain.ai.assistant.dto.request.AssistantRequest;
import org.wonik.coreviaai_be.domain.ai.assistant.dto.request.AssistantStreamRequest;
import org.wonik.coreviaai_be.domain.ai.assistant.dto.response.AssistantResponse;
import org.wonik.coreviaai_be.domain.ai.assistant.service.AssistantChatService;
import org.wonik.coreviaai_be.domain.ai.assistant.service.AssistantService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** AI 도우미. 단건 질문은 저장하지 않고, 스트리밍 질문은 대화로 저장한다. */
@RestController
@RequestMapping("/api/ai/assistant")
@RequiredArgsConstructor
public class AssistantController {

	private final AssistantService assistantService;
	private final AssistantChatService assistantChatService;

	@PostMapping
	public ApiResponse<AssistantResponse> ask(
		final AuditActor actor,
		@Valid @RequestBody final AssistantRequest request
	) {
		return ApiResponse.success(AssistantResponse.from(
			assistantService.ask(actor, request.question(), request.currentNoteId())));
	}

	/** 도구를 고를 수 있는 스트리밍 질문. 답 원문은 이벤트 본문에만 있고 로그에는 남기지 않는다. */
	@PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter stream(
		final AuditActor actor,
		@Valid @RequestBody final AssistantStreamRequest request
	) {
		return assistantChatService.ask(
			actor, request.question(), request.currentNoteId(), request.currentProjectId());
	}
}
