package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskScenario;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.Change;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioPage;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView;

import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import lombok.RequiredArgsConstructor;

/**
 * 리스크 개선 시나리오 저장 및 조회 API.
 */
@RestController
@RequestMapping(
        "/api/projects/{projectId}/risk-analyses/{snapshotId}/scenarios")
@RequiredArgsConstructor
public class RiskScenarioController {

    private final RiskScenarioService service;

    /**
     * 시나리오 저장 요청.
     */
    public record SaveScenarioRequest(

            @NotNull
            UUID requestId,

            @NotBlank
            @Size(max = RiskScenario.MAX_NAME_LENGTH)
            String name,

            @NotEmpty
            @Size(max = 30)
            List<@NotNull Change> changes) {
    }

    /**
     * 시나리오 저장.
     */
    @PostMapping
    public ApiResponse<ScenarioView> save(

            @AuthenticationPrincipal
            final LoginUser viewer,

            @PathVariable @Positive
            final Long projectId,

            @PathVariable @Positive
            final Long snapshotId,

            @Valid @RequestBody
            final SaveScenarioRequest request) {

        return ApiResponse.success(

                service.save(

                        viewer.userId(),

                        projectId,

                        snapshotId,

                        request.requestId(),

                        request.name(),

                        request.changes()));
    }

    /**
     * 저장된 시나리오 목록 조회.
     */
    @GetMapping
    public ApiResponse<ScenarioPage> findPage(

            @AuthenticationPrincipal
            final LoginUser viewer,

            @PathVariable @Positive
            final Long projectId,

            @PathVariable @Positive
            final Long snapshotId,

            @RequestParam(defaultValue = "0")
            @Min(0)
            final int page,

            @RequestParam(defaultValue = "20")
            @Min(1) @Max(50)
            final int size) {

        return ApiResponse.success(

                service.findPage(

                        viewer.userId(),

                        projectId,

                        snapshotId,

                        page,

                        size));
    }

    /**
     * 시나리오 상세 조회.
     */
    @GetMapping("/{scenarioId}")
    public ApiResponse<ScenarioView> find(

            @AuthenticationPrincipal
            final LoginUser viewer,

            @PathVariable @Positive
            final Long projectId,

            @PathVariable @Positive
            final Long snapshotId,

            @PathVariable @Positive
            final Long scenarioId) {

        return ApiResponse.success(

                service.find(

                        viewer.userId(),

                        projectId,

                        snapshotId,

                        scenarioId));
    }
}