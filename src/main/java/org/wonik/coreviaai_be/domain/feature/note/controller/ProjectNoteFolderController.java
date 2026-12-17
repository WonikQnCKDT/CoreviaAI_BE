package org.wonik.coreviaai_be.domain.feature.note.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.RenameNoteFolderRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteFolderResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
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

	@PatchMapping("/{folderId}")
	public ApiResponse<NoteFolderResponse> rename(final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long folderId, @Valid @RequestBody final RenameNoteFolderRequest request) {
		return ApiResponse.success(NoteFolderResponse.from(
			noteService.renameProjectFolder(actor, projectId, folderId, request.name())));
	}

	@DeleteMapping("/{folderId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(final AuditActor actor, @PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long folderId) {
		noteService.deleteProjectFolder(actor, projectId, folderId);
	}
}
