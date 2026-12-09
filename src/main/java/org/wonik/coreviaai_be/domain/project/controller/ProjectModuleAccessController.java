package org.wonik.coreviaai_be.domain.project.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.service.ProjectModuleAccessService;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.note.repository.NoteShareRepository;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/**
 * 이슈·산출물·노트의 조회 입구(FR-PRJ-06). 게시판은 BoardPostController가 담당한다.
 * 기능을 끄면 API 접근을 막는다.
 */
@RestController
@RequestMapping("/api/projects/{projectId}")
@RequiredArgsConstructor
public class ProjectModuleAccessController {

	private final ProjectModuleAccessService moduleAccessService;
	private final NoteShareRepository noteShareRepository;

	@GetMapping("/issues")
	public ApiResponse<List<Long>> issues(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId
	) {
		return ApiResponse.success(moduleAccessService.view(viewer.userId(), projectId, ProjectFeature.ISSUE));
  }
  
	@GetMapping("/posts")
	public ApiResponse<List<Long>> posts(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId
	) {
		return ApiResponse.success(moduleAccessService.view(viewer.userId(), projectId, ProjectFeature.BOARD));
	}

	@GetMapping("/deliverables")
	public ApiResponse<List<Long>> deliverables(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId
	) {
		return ApiResponse.success(moduleAccessService.view(viewer.userId(), projectId, ProjectFeature.DELIVERABLE));
	}

	@GetMapping("/notes")
	public ApiResponse<List<Long>> notes(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId
	) {
		moduleAccessService.view(viewer.userId(), projectId, ProjectFeature.NOTE);
		return ApiResponse.success(noteShareRepository
			.findAllByShareTypeAndTargetIdOrderByIdAsc(NoteShareType.PROJECT, projectId)
			.stream().map(share -> share.getNoteId()).toList());
	}
}
