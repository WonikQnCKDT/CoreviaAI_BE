package org.wonik.coreviaai_be.domain.feature.projectcalendar.controller;

import java.time.Instant;
import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.dto.request.ProjectCalendarEventRequest;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.dto.response.ProjectCalendarItemResponse;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.ProjectCalendarService;
import org.wonik.coreviaai_be.domain.feature.wbs.dto.request.CreateWbsTaskRequest;
import org.wonik.coreviaai_be.domain.feature.wbs.dto.response.WbsTaskChangeResponse;
import org.wonik.coreviaai_be.domain.feature.wbs.service.WbsTaskService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 프로젝트 캘린더(FR-PRJ-06). 기능이 꺼져 있으면 FEATURE_DISABLED, 프로젝트 밖 사용자는 PROJECT_NOT_FOUND. */
@RestController
@RequestMapping("/api/projects/{projectId}/calendar")
@RequiredArgsConstructor
public class ProjectCalendarController {

	private final ProjectCalendarService calendarService;
	private final WbsTaskService taskService;

	@GetMapping
	public ApiResponse<List<ProjectCalendarItemResponse>> find(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@RequestParam final Instant from,
		@RequestParam final Instant to
	) {
		return ApiResponse.success(ProjectCalendarItemResponse.fromAll(
			calendarService.find(loginUser.userId(), projectId, from, to)));
	}

	@PostMapping("/events")
	public ApiResponse<ProjectCalendarItemResponse> create(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final ProjectCalendarEventRequest request
	) {
		return ApiResponse.success(ProjectCalendarItemResponse.from(calendarService.create(
			loginUser.userId(),
			projectId,
			request.normalizedTitle(),
			request.startAt(),
			request.endAt(),
			request.allDayOrFalse())));
	}

	/** 캘린더에서 등록하는 단계 없는 업무. WBS API는 WBS 기능이 켜져 있어야 한다. */
	@PostMapping("/tasks")
	public ApiResponse<WbsTaskChangeResponse> createTask(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final CreateWbsTaskRequest request
	) {
		return ApiResponse.success(WbsTaskChangeResponse.from(
			taskService.createFromCalendarIdempotent(actor, projectId, request.requestId(), request.toCommand())));
	}
}
