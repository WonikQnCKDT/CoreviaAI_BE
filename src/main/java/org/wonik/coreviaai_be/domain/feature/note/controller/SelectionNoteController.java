package org.wonik.coreviaai_be.domain.feature.note.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.SaveSelectionRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.SavedSelectionResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.SelectionNoteService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 선택 텍스트를 개인 노트에 저장한다(FR-PSN-07). */
@RestController
@RequestMapping("/api/me/notes/selections")
@RequiredArgsConstructor
public class SelectionNoteController {

	private final SelectionNoteService selectionNoteService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<SavedSelectionResponse> save(
		@AuthenticationPrincipal final LoginUser loginUser,
		@Valid @RequestBody final SaveSelectionRequest request
	) {
		return ApiResponse.success(selectionNoteService.save(loginUser.userId(), request));
	}
}
