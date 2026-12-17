package org.wonik.coreviaai_be.domain.ai.assistant.controller;

import java.util.regex.Pattern;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.ai.assistant.action.PendingActionConfirmService;
import org.wonik.coreviaai_be.domain.ai.assistant.dto.response.AssistantActionResponse;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.response.ApiResponse;

/** 챗봇이 제안한 저장을 승인하거나 거절한다. 본인 제안만 처리한다. */
@RestController
@RequestMapping("/api/ai/assistant/actions")
public class AssistantActionController {

	private static final Pattern ACTION_ID = Pattern.compile(
		"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

	private final PendingActionConfirmService confirmService;

	public AssistantActionController(final PendingActionConfirmService confirmService) {
		this.confirmService = confirmService;
	}

	@PostMapping("/{actionId}/confirm")
	public ApiResponse<AssistantActionResponse> confirm(
		final AuditActor actor,
		@PathVariable final String actionId
	) {
		return ApiResponse.success(new AssistantActionResponse(confirmService.confirm(actor, requireActionId(actionId))));
	}

	@PostMapping("/{actionId}/reject")
	public ApiResponse<AssistantActionResponse> reject(
		final AuditActor actor,
		@PathVariable final String actionId
	) {
		confirmService.reject(actor, requireActionId(actionId));
		return ApiResponse.success(new AssistantActionResponse(null));
	}

	private static String requireActionId(final String actionId) {
		if (actionId == null || !ACTION_ID.matcher(actionId).matches()) {
			throw new CustomException(ErrorCode.PENDING_ACTION_NOT_FOUND);
		}
		return actionId;
	}
}
