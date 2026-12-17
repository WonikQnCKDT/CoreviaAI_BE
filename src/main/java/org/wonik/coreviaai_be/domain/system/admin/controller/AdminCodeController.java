package org.wonik.coreviaai_be.domain.system.admin.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.system.admin.dto.request.UpdateCodeRequest;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AdminCodeGroupResponse;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AdminCodeResponse;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AdminHistoryResponse;
import org.wonik.coreviaai_be.domain.system.admin.service.AdminCodeService;
import org.wonik.coreviaai_be.domain.system.code.entity.CommonCode;
import org.wonik.coreviaai_be.domain.system.code.service.result.GroupCodes;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * 시스템 관리자의 공통 코드 관리 API(FR-ADM-07). 접근 제어(SYSTEM_ADMIN)는 CoreviaSecurityConfig의 /api/admin/** 규칙이 맡는다.
 * 코드 값은 고정이라(인수 기준: 코드 값 수정·삭제 불가) 코드 추가·수정·삭제와 사용 여부 변경 API는 두지 않는다.
 * 그런 요청은 매핑이 없어 404로 끝난다. 관리자는 정렬 순서만 바꾼다.
 */
@RestController
@RequestMapping("/api/admin/code-groups")
@RequiredArgsConstructor
public class AdminCodeController {

	private static final int MAX_CURSOR_LENGTH = 256;

	private final AdminCodeService adminCodeService;
	private final JsonMapper jsonMapper;

	@GetMapping
	public ApiResponse<List<AdminCodeGroupResponse>> findGroups() {
		return ApiResponse.success(adminCodeService.findGroups().stream().map(AdminCodeGroupResponse::from).toList());
	}

	@GetMapping("/{groupCode}/codes")
	public ApiResponse<List<AdminCodeResponse>> findCodes(
		@PathVariable @Pattern(regexp = CommonCode.GROUP_CODE_PATTERN) final String groupCode
	) {
		final GroupCodes result = adminCodeService.findCodes(groupCode);
		return ApiResponse.success(result.codes().stream()
			.map(code -> AdminCodeResponse.from(result.group().getGroupCode(), code))
			.toList());
	}

	@PatchMapping("/{groupCode}/codes/{code}")
	public ApiResponse<AdminCodeResponse> update(
		final AuditActor actor,
		@PathVariable @Pattern(regexp = CommonCode.GROUP_CODE_PATTERN) final String groupCode,
		@PathVariable @Pattern(regexp = CommonCode.CODE_PATTERN) final String code,
		@Valid @RequestBody final UpdateCodeRequest request
	) {
		return ApiResponse.success(AdminCodeResponse.from(
			groupCode,
			adminCodeService.changeSortOrder(actor, groupCode, code, request.sortOrder())
		));
	}

	@GetMapping("/{groupCode}/codes/{code}/histories")
	public ApiResponse<CursorPage<AdminHistoryResponse>> findHistories(
		@PathVariable @Pattern(regexp = CommonCode.GROUP_CODE_PATTERN) final String groupCode,
		@PathVariable @Pattern(regexp = CommonCode.CODE_PATTERN) final String code,
		@RequestParam(required = false) @Size(max = MAX_CURSOR_LENGTH) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(
			adminCodeService.findHistories(groupCode, code, CursorPageRequest.of(cursor, size))
				.map(result -> AdminHistoryResponse.from(result, jsonMapper))
		);
	}
}
