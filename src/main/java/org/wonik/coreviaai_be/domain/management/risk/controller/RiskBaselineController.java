package org.wonik.coreviaai_be.domain.management.risk.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskBaselineService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskBaselineService.BaselineView;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

@RestController
@RequestMapping("/api/projects/{projectId}/risk-baseline")
@RequiredArgsConstructor
public class RiskBaselineController {

    private final RiskBaselineService service;

    @GetMapping
    public ApiResponse<BaselineView> find(@AuthenticationPrincipal final LoginUser viewer,
            @PathVariable @Positive final Long projectId) {
        return ApiResponse.success(service.find(viewer.userId(), projectId));
    }

    @PostMapping
    public ApiResponse<BaselineView> approve(@AuthenticationPrincipal final LoginUser viewer,
            @PathVariable @Positive final Long projectId, @Valid @RequestBody final ApproveRequest request) {
        return ApiResponse.success(service.approve(viewer.userId(), projectId, request.expectedVersion()));
    }

    public record ApproveRequest(@NotNull @PositiveOrZero Integer expectedVersion) {
    }
}
