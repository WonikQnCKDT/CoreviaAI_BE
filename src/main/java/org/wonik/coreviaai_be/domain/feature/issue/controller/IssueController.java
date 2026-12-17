package org.wonik.coreviaai_be.domain.feature.issue.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.issue.dto.request.SaveIssueRequest;
import org.wonik.coreviaai_be.domain.feature.issue.dto.request.TransitionIssueRequest;
import org.wonik.coreviaai_be.domain.feature.issue.dto.response.IssueHistoryResponse;
import org.wonik.coreviaai_be.domain.feature.issue.dto.response.IssueResponse;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;
import org.wonik.coreviaai_be.domain.feature.issue.service.IssueService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 이슈·결함(FR-ISS-01·02). */
@RestController
@RequestMapping("/api/projects/{projectId}/issues")
@RequiredArgsConstructor
public class IssueController {

	private final IssueService issueService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<IssueResponse> create(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final SaveIssueRequest request
	) {
		return ApiResponse.success(issueService.create(loginUser.userId(), projectId, request));
	}

	@GetMapping
	public ApiResponse<CursorPage<IssueResponse>> findPage(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) final IssueStatus status,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(issueService.findPage(
			loginUser.userId(), projectId, status, CursorPageRequest.of(cursor, size)));
	}

	@GetMapping("/{issueId}")
	public ApiResponse<IssueResponse> find(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long issueId
	) {
		return ApiResponse.success(issueService.find(loginUser.userId(), projectId, issueId));
	}

	@PatchMapping("/{issueId}")
	public ApiResponse<IssueResponse> update(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long issueId,
		@Valid @RequestBody final SaveIssueRequest request
	) {
		return ApiResponse.success(issueService.update(loginUser.userId(), projectId, issueId, request));
	}

	@PostMapping("/{issueId}/transitions")
	public ApiResponse<IssueResponse> transition(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long issueId,
		@Valid @RequestBody final TransitionIssueRequest request
	) {
		return ApiResponse.success(issueService.transition(loginUser.userId(), projectId, issueId, request));
	}

	@GetMapping("/{issueId}/histories")
	public ApiResponse<CursorPage<IssueHistoryResponse>> histories(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long issueId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(issueService.findHistories(
			loginUser.userId(), projectId, issueId, CursorPageRequest.of(cursor, size)));
	}
}
