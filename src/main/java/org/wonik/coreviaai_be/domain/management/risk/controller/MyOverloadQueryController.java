package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.MyOverloadResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.MyOverloadQueryService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

@RestController
@RequestMapping("/api/me/risk-overloads")
@RequiredArgsConstructor
public class MyOverloadQueryController {
	private final MyOverloadQueryService service;

	@GetMapping
	public ApiResponse<MyOverloadResponse> find(
		@AuthenticationPrincipal final LoginUser viewer,
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate startDate,
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate endDate
	) {
		return ApiResponse.success(service.find(viewer.userId(), startDate, endDate));
	}
}
