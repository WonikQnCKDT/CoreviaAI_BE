package org.wonik.coreviaai_be.domain.system.admin.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.system.admin.dto.request.UpdateOperationalRiskSettingsRequest;
import org.wonik.coreviaai_be.domain.system.admin.service.AdminOperationalRiskSettingsService;
import org.wonik.coreviaai_be.domain.system.admin.service.AdminOperationalRiskSettingsService.History;
import org.wonik.coreviaai_be.domain.management.risk.service.OperationalRiskSettings;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** System-admin endpoints for operational risk thresholds (FR-ADM-03). */
@RestController
@RequestMapping("/api/admin/operational-risk-settings")
@RequiredArgsConstructor
public class AdminOperationalRiskSettingsController {
	private final AdminOperationalRiskSettingsService service;

	@GetMapping
	public ApiResponse<OperationalRiskSettings> get() { return ApiResponse.success(service.get()); }

	@PutMapping
	public ApiResponse<OperationalRiskSettings> update(final AuditActor actor, @Valid @RequestBody final UpdateOperationalRiskSettingsRequest request) {
		return ApiResponse.success(service.update(actor, request));
	}

	@GetMapping("/histories")
	public ApiResponse<List<History>> histories() { return ApiResponse.success(service.history()); }
}
