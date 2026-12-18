package org.wonik.coreviaai_be.domain.system.admin.controller;

import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AdminSecurityLogResponse;
import org.wonik.coreviaai_be.domain.system.admin.service.AdminSecurityLogService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** 시스템 관리자 전용, 수정·삭제 기능이 없는 보안·접속 로그 조회(FR-ADM-04). */
@RestController
@RequestMapping("/api/admin/security-logs")
@RequiredArgsConstructor
public class AdminSecurityLogController {
	private static final int MAX_CURSOR_LENGTH = 256;
	private static final int MAX_TYPE_LENGTH = 50;
	private final AdminSecurityLogService service;

	@GetMapping
	public ApiResponse<CursorPage<AdminSecurityLogResponse>> find(
		@RequestParam(required = false) final Instant from,
		@RequestParam(required = false) final Instant to,
		@RequestParam(required = false) @Positive final Long userId,
		@RequestParam(required = false) @Size(max = MAX_TYPE_LENGTH) final String type,
		@RequestParam(required = false) @Size(max = MAX_CURSOR_LENGTH) final String cursor,
		@RequestParam(defaultValue = "20") @Min(1) @Max(100) final int size) {
		return ApiResponse.success(service.find(from, to, userId, type, cursor, size));
	}
}
