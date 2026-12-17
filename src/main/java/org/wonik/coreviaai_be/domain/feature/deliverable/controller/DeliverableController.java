package org.wonik.coreviaai_be.domain.feature.deliverable.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.deliverable.dto.request.AddDeliverableVersionRequest;
import org.wonik.coreviaai_be.domain.feature.deliverable.dto.request.CreateDeliverableRequest;
import org.wonik.coreviaai_be.domain.feature.deliverable.dto.request.DeliverableDecisionRequest;
import org.wonik.coreviaai_be.domain.feature.deliverable.dto.response.DeliverableApprovalResponse;
import org.wonik.coreviaai_be.domain.feature.deliverable.dto.response.DeliverableDetailResponse;
import org.wonik.coreviaai_be.domain.feature.deliverable.dto.response.DeliverableSummaryResponse;
import org.wonik.coreviaai_be.domain.feature.deliverable.service.DeliverableService;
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

/** 산출물 등록·버전·선택적 승인(FR-DOC-05). 기능이 꺼져 있으면 FEATURE_DISABLED. */
@RestController
@RequestMapping("/api/projects/{projectId}/deliverables")
@RequiredArgsConstructor
public class DeliverableController {

	private final DeliverableService deliverableService;

	@GetMapping
	public ApiResponse<CursorPage<DeliverableSummaryResponse>> list(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(deliverableService.list(viewer.userId(), projectId, CursorPageRequest.of(cursor, size))
			.map(DeliverableSummaryResponse::from));
	}

	@GetMapping("/{deliverableId}")
	public ApiResponse<DeliverableDetailResponse> get(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long deliverableId
	) {
		return ApiResponse.success(DeliverableDetailResponse.from(
			deliverableService.get(viewer.userId(), projectId, deliverableId)));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DeliverableDetailResponse> create(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final CreateDeliverableRequest request
	) {
		return ApiResponse.success(DeliverableDetailResponse.from(deliverableService.create(
			actor, projectId, request.title(), request.description(), request.phaseId(), request.fileId(),
			request.approvalRequested())));
	}

	@PostMapping("/{deliverableId}/versions")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DeliverableDetailResponse> addVersion(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long deliverableId,
		@Valid @RequestBody final AddDeliverableVersionRequest request
	) {
		return ApiResponse.success(DeliverableDetailResponse.from(deliverableService.addVersion(
			actor, projectId, request.requestId(), deliverableId, request.comment(), request.fileId(),
			request.approvalRequested())));
	}

	@PostMapping("/{deliverableId}/approval-requests")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DeliverableApprovalResponse> requestApproval(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long deliverableId
	) {
		return ApiResponse.success(DeliverableApprovalResponse.from(
			deliverableService.requestApproval(actor, projectId, deliverableId)));
	}

	@PostMapping("/approval-requests/{requestId}/decision")
	public ApiResponse<DeliverableApprovalResponse> decide(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long requestId,
		@Valid @RequestBody final DeliverableDecisionRequest request
	) {
		return ApiResponse.success(DeliverableApprovalResponse.from(
			deliverableService.decide(actor, projectId, requestId, request.decision(), request.comment())));
	}

	@PostMapping("/approval-requests/{requestId}/cancel")
	public ApiResponse<DeliverableApprovalResponse> cancel(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long requestId
	) {
		return ApiResponse.success(DeliverableApprovalResponse.from(
			deliverableService.cancel(actor, projectId, requestId)));
	}
}
