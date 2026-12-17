package org.wonik.coreviaai_be.domain.system.admin.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.system.admin.dto.request.ReassignPmRequest;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AdminProjectOptionResponse;
import org.wonik.coreviaai_be.domain.system.admin.service.AdminProjectOptionService;
import org.wonik.coreviaai_be.domain.project.dto.response.ProjectPmResponse;
import org.wonik.coreviaai_be.domain.project.service.ProjectPmService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

/**
 * 시스템 관리자의 제한된 프로젝트 관리 API. 일반 프로젝트 조회 권한과 별도로 외부 계정 허용 범위 선택에 필요한 식별자만 제공한다.
 * 접근 제어는 CoreviaSecurityConfig의 /api/admin/** 규칙이 맡는다.
 */
@RestController
@RequestMapping("/api/admin/projects")
@RequiredArgsConstructor
public class AdminProjectController {

	private final ProjectPmService pmService;
	private final AdminProjectOptionService adminProjectOptionService;

	@GetMapping("/options")
	public ApiResponse<CursorPage<AdminProjectOptionResponse>> findOptions(
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(adminProjectOptionService.findPage(CursorPageRequest.of(cursor, size))
			.map(AdminProjectOptionResponse::from));
	}

	@PutMapping("/pm")
	public ApiResponse<ProjectPmResponse> reassignPm(
		final AuditActor actor,
		@Valid @RequestBody final ReassignPmRequest request
	) {
		return ApiResponse.success(ProjectPmResponse.from(pmService.reassign(actor, request.toCommand())));
	}
}
