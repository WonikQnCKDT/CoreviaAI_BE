package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.time.LocalDate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskManualAnalysisService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskManualAnalysisService.AnalysisView;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskManualAnalysisService.HistoryView;

import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 사용자 지정 리스크 분석 API.
 */
@RestController
@RequestMapping("/api/projects/{projectId}/risk-analyses")
@RequiredArgsConstructor
public class RiskManualAnalysisController {

    private final RiskManualAnalysisService service;

    /**
     * 수동 분석 실행 및 결과 저장.
     */
    @PostMapping
    public ApiResponse<AnalysisView> analyze(
            @AuthenticationPrincipal final LoginUser viewer,
            @PathVariable @Positive final Long projectId,
            @Valid @RequestBody final AnalysisRequest request) {

        return ApiResponse.success(
                service.analyze(
                        viewer.userId(),
                        projectId,
                        request.startDate(),
                        request.endDate()));
    }

    /**
     * 수동 분석 이력 조회.
     */
    @GetMapping
    public ApiResponse<HistoryView> history(
            @AuthenticationPrincipal final LoginUser viewer,
            @PathVariable @Positive final Long projectId,

            @RequestParam(defaultValue = "0")
            @Min(0) @Max(10000) final int page,

            @RequestParam(defaultValue = "20")
            @Min(1) @Max(100) final int size) {

        return ApiResponse.success(
                service.history(
                        viewer.userId(),
                        projectId,
                        page,
                        size));
    }

    /**
     * 특정 수동 분석의 상세 결과 조회.
     */
    @GetMapping("/{snapshotId}")
    public ApiResponse<AnalysisView> find(
            @AuthenticationPrincipal final LoginUser viewer,
            @PathVariable @Positive final Long projectId,
            @PathVariable @Positive final Long snapshotId) {

        return ApiResponse.success(
                service.find(
                        viewer.userId(),
                        projectId,
                        snapshotId));
    }

    /**
     * 날짜를 모두 생략하면 기본 5영업일을 사용한다.
     */
    public record AnalysisRequest(
            LocalDate startDate,
            LocalDate endDate) {
    }
}