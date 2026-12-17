package org.wonik.coreviaai_be.domain.feature.note.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.CreateSystemNoteTemplateRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.UpdateNoteTemplateRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteTemplateResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteTemplateService;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 시스템 기본 노트 템플릿 관리. /api/admin/** 는 SYSTEM_ADMIN만 통과한다. */
@RestController
@RequestMapping("/api/admin/note-templates")
@RequiredArgsConstructor
public class AdminNoteTemplateController {

	private final NoteTemplateService templateService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<NoteTemplateResponse> create(@AuthenticationPrincipal final LoginUser admin,
		@Valid @RequestBody final CreateSystemNoteTemplateRequest request) {
		return ApiResponse.success(NoteTemplateResponse.from(
			templateService.createSystemIdempotent(admin.userId(), request.requestId(), request.kind(), request.name(),
				request.content())));
	}

	@PatchMapping("/{templateId}")
	public ApiResponse<NoteTemplateResponse> update(@PathVariable @Positive final Long templateId,
		@Valid @RequestBody final UpdateNoteTemplateRequest request) {
		return ApiResponse.success(NoteTemplateResponse.from(
			templateService.updateSystem(templateId, request.name(), request.content())));
	}

	@DeleteMapping("/{templateId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable @Positive final Long templateId) {
		templateService.deleteSystem(templateId);
	}
}
