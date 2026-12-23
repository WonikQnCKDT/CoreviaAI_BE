package org.wonik.coreviaai_be.domain.system.admin.controller;

import java.time.Instant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AiProposalStatisticsResponse;
import org.wonik.coreviaai_be.domain.system.admin.service.AiProposalStatisticsService;
import org.wonik.global.common.response.ApiResponse;

import lombok.RequiredArgsConstructor;

/** 시스템 관리자 전용 AI 제안 승인률·수정률 조회(NFR-11). /api/admin/** 권한은 보안 설정이 확인한다. */
@RestController
@RequestMapping("/api/admin/ai-proposal-statistics")
@RequiredArgsConstructor
public class AdminAiProposalStatisticsController {

	private final AiProposalStatisticsService service;

	/** from 포함, to 제외. 생략하면 최근 30일. */
	@GetMapping
	public ApiResponse<AiProposalStatisticsResponse> find(
		@RequestParam(required = false) final Instant from,
		@RequestParam(required = false) final Instant to
	) {
		return ApiResponse.success(service.find(from, to));
	}
}
