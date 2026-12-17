package org.wonik.coreviaai_be.domain.management.report.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.report.dto.request.CreateWeeklyReportRequest;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse;
import org.wonik.coreviaai_be.domain.management.report.service.WeeklyReportService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 주간 리포트 초안(FR-RPT-01). PM만 만들고, 자동 발송과 PDF는 만들지 않는다. */
@Validated
@RestController
@RequestMapping("/api/projects/{projectId}/weekly-report-drafts")
@RequiredArgsConstructor
public class WeeklyReportController {

	private final WeeklyReportService weeklyReportService;

	@PostMapping
	public ApiResponse<WeeklyReportResponse> create(
		@AuthenticationPrincipal final LoginUser viewer,
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final CreateWeeklyReportRequest request
	) {
		return ApiResponse.success(weeklyReportService.draft(
			viewer.userId(), projectId, request.startDate(), request.endDate(), actor));
	}
}
