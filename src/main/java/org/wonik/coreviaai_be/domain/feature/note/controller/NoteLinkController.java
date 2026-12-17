package org.wonik.coreviaai_be.domain.feature.note.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.CreateNoteLinkRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteLinkResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 노트와 업무·개인 일정·마일스톤 연결(FR-PSN-05). 본인 노트에만 연결하며 대상은 볼 수 있는 항목만 허용한다. */
@RestController
@RequestMapping("/api/me/notes/{noteId}/links")
@RequiredArgsConstructor
public class NoteLinkController {

	private final NoteService noteService;

	@GetMapping
	public ApiResponse<List<NoteLinkResponse>> list(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId) {
		return ApiResponse.success(noteService.listLinks(viewer.userId(), noteId).stream()
			.map(NoteLinkResponse::from).toList());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<NoteLinkResponse> create(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId, @Valid @RequestBody final CreateNoteLinkRequest request) {
		return ApiResponse.success(NoteLinkResponse.from(
			noteService.addLink(viewer.userId(), noteId, request.targetType(), request.targetId())));
	}

	@DeleteMapping("/{linkId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal final LoginUser viewer, @PathVariable @Positive final Long noteId,
		@PathVariable @Positive final Long linkId) {
		noteService.removeLink(viewer.userId(), noteId, linkId);
	}
}
