package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.time.LocalDate;

import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.OverloadPeriodResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.OverloadPeriodQueryService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

@RestController
@RequestMapping("/api/projects/{projectId}/risk-overloads/preview")
@RequiredArgsConstructor
public class OverloadPeriodQueryController {

	private final OverloadPeriodQueryService queryService;

	@GetMapping
	public ApiResponse<OverloadPeriodResponse> find(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate startDate,
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate endDate
	) {
		return ApiResponse.success(queryService.find(viewer.userId(), projectId, startDate, endDate));
	}
}
