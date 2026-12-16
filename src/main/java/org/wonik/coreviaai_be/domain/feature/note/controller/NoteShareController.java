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
import org.wonik.coreviaai_be.domain.feature.note.dto.request.CreateNoteShareRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteShareResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteShareService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 노트 공유 관리(FR-PSN-05). 공유 추가·조회·해제는 소유자만 한다. */
@RestController
@RequestMapping("/api/me/notes/{noteId}/shares")
@RequiredArgsConstructor
public class NoteShareController {

	private final NoteShareService noteShareService;

	@GetMapping
	public ApiResponse<List<NoteShareResponse>> list(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId) {
		return ApiResponse.success(noteShareService.listShares(viewer.userId(), noteId).stream()
			.map(NoteShareResponse::from).toList());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<NoteShareResponse> create(final AuditActor actor,
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId, @Valid @RequestBody final CreateNoteShareRequest request) {
		return ApiResponse.success(NoteShareResponse.from(noteShareService.share(
			actor, viewer.userId(), noteId, request.shareType(), request.targetId())));
	}

	@DeleteMapping("/{shareId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(final AuditActor actor, @AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId, @PathVariable @Positive final Long shareId) {
		noteShareService.revoke(actor, viewer.userId(), noteId, shareId);
	}
}
