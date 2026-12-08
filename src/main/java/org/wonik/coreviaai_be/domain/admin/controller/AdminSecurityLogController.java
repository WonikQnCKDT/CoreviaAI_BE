package org.wonik.coreviaai_be.domain.admin.controller;

import java.time.Instant;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.admin.dto.response.AdminSecurityLogResponse;
import org.wonik.coreviaai_be.domain.admin.service.AdminSecurityLogService;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** 시스템 관리자 전용, 수정·삭제 기능이 없는 보안·접속 로그 조회(FR-ADM-04). */
@RestController
@RequestMapping("/api/admin/security-logs")
@RequiredArgsConstructor
public class AdminSecurityLogController {
	private final AdminSecurityLogService service;

	@GetMapping
	public ApiResponse<List<AdminSecurityLogResponse>> find(
		@RequestParam(required = false) final Instant from,
		@RequestParam(required = false) final Instant to,
		@RequestParam(required = false) @Positive final Long userId,
		@RequestParam(required = false) @Size(max = 50) final String type) {
		return ApiResponse.success(service.find(from, to, userId, type));
	}
}
