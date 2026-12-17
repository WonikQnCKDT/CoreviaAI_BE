package org.wonik.coreviaai_be.domain.management.risk.controller;

import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

@RestController
@RequestMapping("/api/projects/{projectId}/risk-response")
@RequiredArgsConstructor
public class RiskMitigationController {

    private final RiskMitigationService responseService;

    @PostMapping
    public ApiResponse<RiskMitigationService.Response> generate(

            @AuthenticationPrincipal
            final LoginUser viewer,

            @PathVariable
            @Positive
            final Long projectId,

            @RequestParam(required = false)
            @Positive
            final Long snapshotId

    ) {

        return ApiResponse.success(
                responseService.generate(
                        viewer.userId(),
                        projectId,
                        snapshotId
                )
        );
    }
}