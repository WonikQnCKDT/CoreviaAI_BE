package org.wonik.coreviaai_be.domain.note.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.note.dto.response.NoteFolderResponse;
import org.wonik.coreviaai_be.domain.note.service.NoteService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 프로젝트 노트 폴더 목록. 가시성·기능 활성 여부는 서버에서 다시 확인한다. */
@RestController
@RequestMapping("/api/projects/{projectId}/note-folders")
@RequiredArgsConstructor
public class ProjectNoteFolderController {

	private final NoteService noteService;

	@GetMapping
	public ApiResponse<List<NoteFolderResponse>> list(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId) {
		return ApiResponse.success(noteService.listProjectFolders(viewer.userId(), projectId).stream()
			.map(NoteFolderResponse::from).toList());
	}
}