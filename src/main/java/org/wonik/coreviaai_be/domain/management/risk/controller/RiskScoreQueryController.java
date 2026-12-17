package org.wonik.coreviaai_be.domain.management.risk.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreHistoryResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScoreQueryService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

@RestController
@RequestMapping("/api/projects/{projectId}/risk-score")
@RequiredArgsConstructor
public class RiskScoreQueryController {

	private final RiskScoreQueryService queryService;

	@GetMapping
	public ApiResponse<RiskScoreResponse> find(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) @Positive final Long snapshotId,
		@RequestParam(defaultValue = "false") final boolean includeTasks
	) {
		return ApiResponse.success(queryService.find(viewer.userId(), projectId, snapshotId, includeTasks));
	}

	@GetMapping("/history")
	public ApiResponse<RiskScoreHistoryResponse> history(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "20") @Min(1) @Max(100) final int size
	) {
		return ApiResponse.success(queryService.history(viewer.userId(), projectId, cursor, size));
	}
}
