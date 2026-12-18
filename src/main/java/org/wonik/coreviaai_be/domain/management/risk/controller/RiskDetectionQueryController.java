package org.wonik.coreviaai_be.domain.management.risk.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;

/** Project-visible risk detections for the dashboard and risk panel. */
@RestController
@RequestMapping("/api/projects/{projectId}/risk-detections")
@RequiredArgsConstructor
public class RiskDetectionQueryController {
	private final RiskDetectionQueryService queryService;

	@GetMapping
	public ApiResponse<RiskDetectionListResponse> find(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@RequestParam(defaultValue = "DELAY") @Pattern(regexp = "DELAY") final String type
	) {
		return ApiResponse.success(queryService.findDelays(viewer.userId(), projectId));
	}
}
