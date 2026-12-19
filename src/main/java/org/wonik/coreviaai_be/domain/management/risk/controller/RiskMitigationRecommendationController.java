package org.wonik.coreviaai_be.domain.management.risk.controller;

import jakarta.validation.constraints.Positive;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationExplanationService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationExplanationService.ExplanationView;

import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationProjectAdvisory;

import lombok.RequiredArgsConstructor;

/**
 * 리스크 개선 대응 방안 조회 및 설명 생성 API.
 */
@RestController
@RequestMapping(
        "/api/projects/{projectId}/risk-analyses/{snapshotId}/recommendations")
@RequiredArgsConstructor
public class RiskMitigationRecommendationController {

    private final RiskMitigationRecommendationService service;

    private final RiskMitigationExplanationService explanationService;

    /**
     * 정량 검증된 자동 대응 방안 조회.
     *
     * LLM을 호출하지 않는다.
     */
    @GetMapping
    public ApiResponse<RecommendationView> recommend(

            @AuthenticationPrincipal
            final LoginUser viewer,

            @PathVariable @Positive
            final Long projectId,

            @PathVariable @Positive
            final Long snapshotId) {

        return ApiResponse.success(
                service.recommend(
                        viewer.userId(),
                        projectId,
                        snapshotId));
    }

    /**
     * 검증된 대응 방안의 AI 설명 생성.
     *
     * 기존 위험 점수 및 대응 우선순위는 유지한다.
     */
    @PostMapping("/explanations")
    public ApiResponse<ExplanationView> explain(

            @AuthenticationPrincipal
            final LoginUser viewer,

            @PathVariable @Positive
            final Long projectId,

            @PathVariable @Positive
            final Long snapshotId) {

        return ApiResponse.success(
                explanationService.explain(
                        viewer.userId(),
                        projectId,
                        snapshotId));
    }
    /**
     * Project-level review. No changes are applied to project data or engine ranking.
     */
    @PostMapping("/advisory")
    public ApiResponse<RiskMitigationProjectAdvisory.View> advise(
            @AuthenticationPrincipal final LoginUser viewer,
            @PathVariable @Positive final Long projectId,
            @PathVariable @Positive final Long snapshotId) {
        return ApiResponse.success(explanationService.advise(viewer.userId(), projectId, snapshotId));
    }
}
