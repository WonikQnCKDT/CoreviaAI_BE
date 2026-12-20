package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService.SimulationView;

import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import lombok.RequiredArgsConstructor;

/**
 * 리스크 개선 가상 시뮬레이션 API.
 */
@RestController
@RequestMapping(
        "/api/projects/{projectId}/risk-analyses/{snapshotId}/simulations")
@RequiredArgsConstructor
public class RiskSimulationController {

    private final RiskSimulationService service;

    /**
     * 저장된 분석 결과를 기준으로 가상의 업무 조건을 계산한다.
     */
    @PostMapping
    public ApiResponse<SimulationView> simulate(
            @AuthenticationPrincipal final LoginUser viewer,

            @PathVariable @Positive final Long projectId,

            @PathVariable @Positive final Long snapshotId,

            @Valid @RequestBody final SimulationRequest request) {

        return ApiResponse.success(
                service.simulate(
                        viewer.userId(),
                        projectId,
                        snapshotId,
                        request.changes().stream().map(RiskChangeInput::toChange).toList()));
    }

    /**
     * 가상 변경 조건 목록.
     */
    public record SimulationRequest(

            @NotEmpty
            @Size(max = 30)
            List<@NotNull RiskChangeInput> changes) {
    }
}