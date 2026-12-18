package org.wonik.coreviaai_be.domain.management.missingtask.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.missingtask.dto.MissingTaskResponse;
import org.wonik.coreviaai_be.domain.management.missingtask.service.MissingTaskQueryService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 누락 의심 목록(FR-TSK-11). */
@RestController
@RequestMapping("/api/projects/{projectId}/missing-tasks")
@RequiredArgsConstructor
public class MissingTaskController {

	private final MissingTaskQueryService queryService;

	@GetMapping
	public ApiResponse<CursorPage<MissingTaskResponse>> list(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(queryService.list(viewer.userId(), projectId, CursorPageRequest.of(cursor, size)));
	}
}
