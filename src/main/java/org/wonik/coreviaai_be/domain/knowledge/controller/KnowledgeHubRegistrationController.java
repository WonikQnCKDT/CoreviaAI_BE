package org.wonik.coreviaai_be.domain.knowledge.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.knowledge.dto.request.CreateKnowledgeRegistrationRequest;
import org.wonik.coreviaai_be.domain.knowledge.dto.response.KnowledgeHubRegistrationResponse;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubRegistrationService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 개인 노트의 지식 허브 등록 요청과 내 요청 목록(FR-KB-05). */
@RestController
@RequestMapping("/api/me/knowledge-hub/registrations")
@RequiredArgsConstructor
public class KnowledgeHubRegistrationController {

	private final KnowledgeHubRegistrationService registrationService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<KnowledgeHubRegistrationResponse> request(@AuthenticationPrincipal final LoginUser viewer,
		@Valid @RequestBody final CreateKnowledgeRegistrationRequest request) {
		return ApiResponse.success(KnowledgeHubRegistrationResponse.from(
			registrationService.request(viewer.userId(), request.noteId())));
	}

	@GetMapping
	public ApiResponse<List<KnowledgeHubRegistrationResponse>> listMine(@AuthenticationPrincipal final LoginUser viewer) {
		return ApiResponse.success(registrationService.listMine(viewer.userId()).stream()
			.map(KnowledgeHubRegistrationResponse::from)
			.toList());
	}
}
