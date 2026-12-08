package org.wonik.coreviaai_be.domain.project.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.project.service.ProjectInactivityService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** PM actions for FR-PRJ-13; normal project writes are rejected by ProjectActionGate while archived. */
@RestController
@RequestMapping("/api/projects/{projectId}/inactivity")
@RequiredArgsConstructor
public class ProjectInactivityController {

	private final ProjectInactivityService inactivityService;

	@PostMapping("/keep")
	public ApiResponse<Void> keepActive(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId
	) {
		inactivityService.keepActive(loginUser.userId(), projectId);
		return ApiResponse.success(null);
	}

	@PostMapping("/restore")
	public ApiResponse<Void> restore(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId
	) {
		inactivityService.restore(loginUser.userId(), projectId);
		return ApiResponse.success(null);
	}
}
