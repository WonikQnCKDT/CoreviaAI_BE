package org.wonik.coreviaai_be.domain.knowledge.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.knowledge.dto.response.KnowledgeHubEntryResponse;
import org.wonik.coreviaai_be.domain.knowledge.dto.response.KnowledgeHubVersionResponse;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** 지식 허브 승인 버전 열람·검색·버전 이력(FR-KB-01). 공개된 승인 버전만 응답한다. */
@RestController
@RequestMapping("/api/knowledge-hub/entries")
@RequiredArgsConstructor
public class KnowledgeHubBrowseController {

	private final KnowledgeHubBrowseService browseService;

	@GetMapping
	public ApiResponse<CursorPage<KnowledgeHubEntryResponse>> browse(@AuthenticationPrincipal final LoginUser viewer,
		@RequestParam(required = false) @Size(max = 100) final String q,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size) {
		final CursorPageRequest page = CursorPageRequest.of(cursor, size);
		return ApiResponse.success(browseService.browse(viewer.userId(), q, page)
			.map(KnowledgeHubEntryResponse::from));
	}

	@GetMapping("/{registrationId}")
	public ApiResponse<KnowledgeHubEntryResponse> get(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long registrationId) {
		return ApiResponse.success(KnowledgeHubEntryResponse.from(
			browseService.getPublished(viewer.userId(), registrationId)));
	}

	@GetMapping("/{registrationId}/versions")
	public ApiResponse<List<KnowledgeHubVersionResponse>> versions(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long registrationId) {
		return ApiResponse.success(browseService.versionHistory(viewer.userId(), registrationId).stream()
			.map(KnowledgeHubVersionResponse::from)
			.toList());
	}
}
