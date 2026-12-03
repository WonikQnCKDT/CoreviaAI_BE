package org.wonik.coreviaai_be.domain.project.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.project.dto.request.UpdateActionPermissionsRequest;
import org.wonik.coreviaai_be.domain.project.dto.response.ActionPermissionResponse;
import org.wonik.coreviaai_be.domain.project.service.ProjectActionPermissionService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 액터별 행위 권한(FR-PRJ-15). 조회는 프로젝트를 볼 수 있는 사용자, 변경은 PM만 한다.
 */
@RestController
@RequestMapping("/api/projects/{projectId}/action-permissions")
@RequiredArgsConstructor
public class ProjectActionPermissionController {

	private final ProjectActionPermissionService permissionService;

	@GetMapping
	public ApiResponse<List<ActionPermissionResponse>> findMatrix(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId
	) {
		return ApiResponse.success(
			permissionService.findMatrix(loginUser.userId(), projectId).stream()
				.map(ActionPermissionResponse::from)
				.toList()
		);
	}

	@PatchMapping
	public ApiResponse<List<ActionPermissionResponse>> update(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final UpdateActionPermissionsRequest request
	) {
		permissionService.update(actor, projectId, request.toCommands());
		return ApiResponse.success(
			permissionService.findMatrix(actor.userId(), projectId).stream()
				.map(ActionPermissionResponse::from)
				.toList()
		);
	}
}
