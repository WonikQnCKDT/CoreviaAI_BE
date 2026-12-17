package org.wonik.coreviaai_be.domain.management.elaboration.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.elaboration.dto.AcceptTaskElaborationRequest;
import org.wonik.coreviaai_be.domain.management.elaboration.dto.TaskElaborationResponse;
import org.wonik.coreviaai_be.domain.management.elaboration.service.TaskElaborationService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 업무 구체화는 요청할 때만 실행한다(FR-TSK-11). 저장 시 자동 실행과 대화형 재생성은 없다. */
@RestController
@RequestMapping("/api/projects/{projectId}/tasks/{taskId}")
@RequiredArgsConstructor
public class TaskElaborationController {

	private final TaskElaborationService elaborationService;

	@PostMapping("/elaboration")
	public ApiResponse<TaskElaborationResponse> request(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long taskId
	) {
		return ApiResponse.success(elaborationService.request(actor, projectId, taskId));
	}

	@PostMapping("/elaborations/{draftId}/accept")
	public ApiResponse<TaskElaborationResponse> accept(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long taskId,
		@PathVariable @Positive final Long draftId,
		@Valid @RequestBody final AcceptTaskElaborationRequest request
	) {
		return ApiResponse.success(elaborationService.accept(actor, projectId, taskId, draftId, request));
	}

	@PostMapping("/elaborations/{draftId}/reject")
	public ApiResponse<TaskElaborationResponse> reject(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long taskId,
		@PathVariable @Positive final Long draftId
	) {
		return ApiResponse.success(elaborationService.reject(actor, projectId, taskId, draftId));
	}
}
