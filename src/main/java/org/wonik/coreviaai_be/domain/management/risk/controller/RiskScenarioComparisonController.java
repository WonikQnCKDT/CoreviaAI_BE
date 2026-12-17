package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioComparisonService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioComparisonService.ComparisonView;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping(
        "/api/projects/{projectId}"
        + "/risk-analyses/{snapshotId}"
        + "/scenarios")
public class RiskScenarioComparisonController {

    private final RiskScenarioComparisonService comparisonService;

    /**
     * 동일 기준 분석에 속한 저장 시나리오 비교.
     *
     * 조회 목적의 API이며 DB에는 새로운 결과를 저장하지 않는다.
     */
    @PostMapping("/compare")
    public ApiResponse<ComparisonView> compare(
            @AuthenticationPrincipal final LoginUser viewer,

            @PathVariable
            @Positive
            final Long projectId,

            @PathVariable
            @Positive
            final Long snapshotId,

            @Valid
            @RequestBody
            final CompareScenarioRequest request) {

        return ApiResponse.success(
                comparisonService.compare(
                        viewer.userId(),
                        projectId,
                        snapshotId,
                        request.scenarioIds()));
    }

    public record CompareScenarioRequest(

            @NotNull
            @Size(
                    min = RiskScenarioComparisonService.MIN_SCENARIOS,
                    max = RiskScenarioComparisonService.MAX_SCENARIOS)
            List<@NotNull @Positive Long> scenarioIds
    ) {
    }
}