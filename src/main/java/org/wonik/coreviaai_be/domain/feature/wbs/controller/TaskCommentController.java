package org.wonik.coreviaai_be.domain.feature.wbs.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.wbs.dto.request.CreateTaskCommentRequest;
import org.wonik.coreviaai_be.domain.feature.wbs.dto.request.SaveTaskCommentRequest;
import org.wonik.coreviaai_be.domain.feature.wbs.dto.response.TaskCommentResponse;
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskCommentService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 업무 코멘트·멘션(FR-TSK-06). 수행 이력 조회는 기존 /histories를 그대로 쓴다. */
@RestController
@RequestMapping("/api/projects/{projectId}/tasks/{taskId}/comments")
@RequiredArgsConstructor
public class TaskCommentController {

	private final TaskCommentService commentService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<TaskCommentResponse> create(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long taskId,
		@Valid @RequestBody final CreateTaskCommentRequest request
	) {
		return ApiResponse.success(TaskCommentResponse.from(commentService.create(
			loginUser.userId(), projectId, taskId, request.requestId(), request.content(), request.mentionUserIds())));
	}

	@GetMapping
	public ApiResponse<CursorPage<TaskCommentResponse>> findPage(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long taskId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(commentService.findPage(
			loginUser.userId(), projectId, taskId, CursorPageRequest.of(cursor, size))
			.map(TaskCommentResponse::from));
	}

	@PatchMapping("/{commentId}")
	public ApiResponse<TaskCommentResponse> update(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long taskId,
		@PathVariable @Positive final Long commentId,
		@Valid @RequestBody final SaveTaskCommentRequest request
	) {
		return ApiResponse.success(TaskCommentResponse.from(commentService.update(
			loginUser.userId(), projectId, taskId, commentId, request.content(), request.mentionUserIds())));
	}

	@DeleteMapping("/{commentId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long taskId,
		@PathVariable @Positive final Long commentId
	) {
		commentService.delete(loginUser.userId(), projectId, taskId, commentId);
	}
}
