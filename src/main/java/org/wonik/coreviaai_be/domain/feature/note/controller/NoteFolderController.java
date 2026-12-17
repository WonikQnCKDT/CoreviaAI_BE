package org.wonik.coreviaai_be.domain.feature.note.controller;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.CreateNoteFolderRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.RenameNoteFolderRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.MoveNoteFolderRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteFolderResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 개인 노트 폴더(FR-PSN-05). 본인 폴더만 다룬다. */
@RestController
@RequestMapping("/api/me/note-folders")
@RequiredArgsConstructor
public class NoteFolderController {

	private final NoteService noteService;

	@GetMapping
	public ApiResponse<List<NoteFolderResponse>> list(@AuthenticationPrincipal final LoginUser viewer) {
		return ApiResponse.success(noteService.listFolders(viewer.userId()).stream()
			.map(NoteFolderResponse::from).toList());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<NoteFolderResponse> create(@AuthenticationPrincipal final LoginUser viewer,
		@Valid @RequestBody final CreateNoteFolderRequest request) {
		return ApiResponse.success(NoteFolderResponse.from(noteService.createFolderIdempotent(viewer.userId(),
			request.requestId(), request.parentId(), request.name())));
	}

	@PatchMapping("/{folderId}")
	public ApiResponse<NoteFolderResponse> rename(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long folderId, @Valid @RequestBody final RenameNoteFolderRequest request) {
		return ApiResponse.success(NoteFolderResponse.from(
			noteService.renameFolder(viewer.userId(), folderId, request.name())));
	}

	@DeleteMapping("/{folderId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal final LoginUser viewer, @PathVariable @Positive final Long folderId) {
		noteService.deleteFolder(viewer.userId(), folderId);
	}

	@PatchMapping("/{folderId}/move")
	public ApiResponse<NoteFolderResponse> move(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long folderId, @RequestBody final MoveNoteFolderRequest request) {
		return ApiResponse.success(NoteFolderResponse.from(
			noteService.moveFolder(viewer.userId(), folderId, request.parentId())));
	}
}
