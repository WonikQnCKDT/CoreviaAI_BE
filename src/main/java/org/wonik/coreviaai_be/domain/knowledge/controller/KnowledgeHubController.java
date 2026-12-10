package org.wonik.coreviaai_be.domain.knowledge.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.knowledge.dto.request.CompanyNoteRequest;
import org.wonik.coreviaai_be.domain.knowledge.dto.request.RejectKnowledgeRegistrationRequest;
import org.wonik.coreviaai_be.domain.knowledge.dto.response.KnowledgeHubRegistrationResponse;
import org.wonik.coreviaai_be.domain.knowledge.dto.response.CompanyNoteResponse;
import org.wonik.coreviaai_be.domain.knowledge.dto.response.KnowledgeHubReviewNoteResponse;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteService;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubRegistrationService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/**
 * 지식 허브 관리 API(FR-KB-05). 관리자 기능은 /api/admin 밖에 둔다. /api/admin/** 는 시스템 관리자만 통과하므로
 * 지식 허브 관리자 역할은 서비스 계층의 KnowledgeHubAdminPolicy로 판정한다.
 */
@RestController
@RequestMapping("/api/knowledge-hub")
@RequiredArgsConstructor
public class KnowledgeHubController {

	private final KnowledgeHubRegistrationService registrationService;
	private final KnowledgeHubCompanyNoteService companyNoteService;

	@GetMapping("/registrations")
	public ApiResponse<List<KnowledgeHubRegistrationResponse>> listRegistrations(
		@AuthenticationPrincipal final LoginUser admin,
		@RequestParam(required = false) final KnowledgeRegistrationStatus status) {
		return ApiResponse.success(registrationService.listForAdmin(admin.userId(), status).stream()
			.map(KnowledgeHubRegistrationResponse::from)
			.toList());
	}

	@GetMapping("/registrations/{registrationId}/note")
	public ApiResponse<KnowledgeHubReviewNoteResponse> getRegistrationSource(@AuthenticationPrincipal final LoginUser admin,
		@PathVariable @Positive final Long registrationId) {
		return ApiResponse.success(KnowledgeHubReviewNoteResponse.from(
			registrationService.getSourceNoteForAdmin(admin.userId(), registrationId)));
	}

	@PostMapping("/registrations/{registrationId}/approve")
	public ApiResponse<KnowledgeHubRegistrationResponse> approve(@AuthenticationPrincipal final LoginUser admin,
		@PathVariable @Positive final Long registrationId) {
		return ApiResponse.success(KnowledgeHubRegistrationResponse.from(
			registrationService.approve(admin.userId(), registrationId)));
	}

	@PostMapping("/registrations/{registrationId}/reject")
	public ApiResponse<KnowledgeHubRegistrationResponse> reject(@AuthenticationPrincipal final LoginUser admin,
		@PathVariable @Positive final Long registrationId,
		@Valid @RequestBody final RejectKnowledgeRegistrationRequest request) {
		return ApiResponse.success(KnowledgeHubRegistrationResponse.from(
			registrationService.reject(admin.userId(), registrationId, request.reason())));
	}

	@PostMapping("/registrations/{registrationId}/revoke")
	public ApiResponse<KnowledgeHubRegistrationResponse> revoke(@AuthenticationPrincipal final LoginUser admin,
		@PathVariable @Positive final Long registrationId) {
		return ApiResponse.success(KnowledgeHubRegistrationResponse.from(
			registrationService.revoke(admin.userId(), registrationId)));
	}

	@GetMapping("/company-notes")
	public ApiResponse<List<CompanyNoteResponse>> listCompanyNotes(@AuthenticationPrincipal final LoginUser viewer) {
		final boolean readOnly = companyNoteService.isReadOnlyFor(viewer.userId());
		return ApiResponse.success(companyNoteService.list().stream()
			.map(note -> CompanyNoteResponse.from(note, readOnly)).toList());
	}

	@PostMapping("/company-notes")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CompanyNoteResponse> createCompanyNote(@AuthenticationPrincipal final LoginUser admin,
		@Valid @RequestBody final CompanyNoteRequest request) {
		return ApiResponse.success(CompanyNoteResponse.from(
			companyNoteService.create(admin.userId(), request.title(), request.content()), false));
	}

	@PatchMapping("/company-notes/{noteId}")
	public ApiResponse<CompanyNoteResponse> updateCompanyNote(@AuthenticationPrincipal final LoginUser admin,
		@PathVariable @Positive final Long noteId, @Valid @RequestBody final CompanyNoteRequest request) {
		return ApiResponse.success(CompanyNoteResponse.from(
			companyNoteService.update(admin.userId(), noteId, request.title(), request.content()), false));
	}

	@DeleteMapping("/company-notes/{noteId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteCompanyNote(@AuthenticationPrincipal final LoginUser admin,
		@PathVariable @Positive final Long noteId) {
		companyNoteService.delete(admin.userId(), noteId);
	}
}
