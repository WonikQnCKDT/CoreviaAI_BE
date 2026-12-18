package org.wonik.coreviaai_be.domain.project.controller;


import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.project.dto.request.PhaseGateDecisionRequest;
import org.wonik.coreviaai_be.domain.project.dto.response.PhaseGateHistoryResponse;
import org.wonik.coreviaai_be.domain.project.dto.response.ProjectPhaseResponse;
import org.wonik.coreviaai_be.domain.project.service.ProjectPhaseGateService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.wonik.coreviaai_be.domain.project.dto.request.PhaseTransitionRequest;

/** 단계 시작·완료와 게이트 판정·이력(FR-PRJ-05). */
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectPhaseGateController {

	private final ProjectPhaseGateService phaseGateService;

	@PostMapping("/{projectId}/phases/{phaseId}/start")
	public ApiResponse<ProjectPhaseResponse> start(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long phaseId,
		@Valid @RequestBody final PhaseTransitionRequest request
	) {
		return ApiResponse.success(ProjectPhaseResponse.from(
			phaseGateService.startIdempotent(actor, request.requestId(), projectId, phaseId)));
	}

	@PostMapping("/{projectId}/phases/{phaseId}/complete")
	public ApiResponse<ProjectPhaseResponse> complete(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long phaseId,
		@Valid @RequestBody final PhaseTransitionRequest request
	) {
		return ApiResponse.success(ProjectPhaseResponse.from(
			phaseGateService.completeIdempotent(actor, request.requestId(), projectId, phaseId)));
	}

	@PostMapping("/{projectId}/phases/{phaseId}/gate-decision")
	public ApiResponse<ProjectPhaseResponse> decideGate(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long phaseId,
		@Valid @RequestBody final PhaseGateDecisionRequest request
	) {
		return ApiResponse.success(ProjectPhaseResponse.from(phaseGateService.decideGateIdempotent(actor,
			request.requestId(), projectId, phaseId, request.decision(), request.comment())));
	}

	@GetMapping("/{projectId}/phases/{phaseId}/gate-histories")
	public ApiResponse<CursorPage<PhaseGateHistoryResponse>> findGateHistories(
		@AuthenticationPrincipal final LoginUser loginUser,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long phaseId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		final CursorPageRequest page = CursorPageRequest.of(cursor, size);
		return ApiResponse.success(
			phaseGateService.findHistories(loginUser.userId(), projectId, phaseId, page)
				.map(PhaseGateHistoryResponse::from)
		);
	}
}
