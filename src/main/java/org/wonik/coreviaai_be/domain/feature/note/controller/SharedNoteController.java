package org.wonik.coreviaai_be.domain.feature.note.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.SharedNoteSummaryResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteShareService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

/** 나에게 공유된 노트 목록(FR-PSN-05). 읽기 전용이며, 노트 상세는 /api/me/notes/{noteId}로 읽는다. */
@RestController
@RequestMapping("/api/me/shared-notes")
@RequiredArgsConstructor
public class SharedNoteController {

	private final NoteShareService noteShareService;

	@GetMapping
	public ApiResponse<CursorPage<SharedNoteSummaryResponse>> list(@AuthenticationPrincipal final LoginUser viewer,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size) {
		final CursorPageRequest page = CursorPageRequest.of(cursor, size);
		return ApiResponse.success(noteShareService.listSharedWithMe(viewer.userId(), page)
			.map(SharedNoteSummaryResponse::from));
	}
}
