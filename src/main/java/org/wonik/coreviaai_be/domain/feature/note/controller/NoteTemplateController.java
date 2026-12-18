package org.wonik.coreviaai_be.domain.feature.note.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.ApplyNoteTemplateRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.CreateNoteTemplateRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.UpdateNoteTemplateRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.NoteTemplateWorklogFields;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteResponse;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteTemplatePreviewResponse;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteTemplateResponse;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateScope;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteTemplateService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 노트 템플릿 조회·개인/프로젝트 템플릿 관리(FR-PSN-08). 시스템 템플릿 관리는 관리자 API에서 한다. */
@RestController
@RequestMapping("/api/me/note-templates")
@RequiredArgsConstructor
public class NoteTemplateController {

	private final NoteTemplateService templateService;

	@GetMapping
	public ApiResponse<CursorPage<NoteTemplateResponse>> list(@AuthenticationPrincipal final LoginUser viewer,
		@RequestParam final NoteTemplateScope scope,
		@RequestParam(required = false) @Positive final Long projectId,
		@RequestParam(required = false) final NoteTag tag,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size) {
		final CursorPageRequest page = CursorPageRequest.of(cursor, size);
		return ApiResponse.success(templateService.list(viewer.userId(), scope, projectId, tag, page)
			.map(NoteTemplateResponse::from));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<NoteTemplateResponse> create(@AuthenticationPrincipal final LoginUser viewer,
		@Valid @RequestBody final CreateNoteTemplateRequest request) {
		return ApiResponse.success(NoteTemplateResponse.from(templateService.createIdempotent(viewer.userId(),
			request.requestId(), request.scope(), request.projectId(), request.kind(), request.name(),
			request.content(), request.sourceNoteId())));
	}

	@GetMapping("/{templateId}")
	public ApiResponse<NoteTemplateResponse> get(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long templateId) {
		return ApiResponse.success(NoteTemplateResponse.from(templateService.get(viewer.userId(), templateId)));
	}

	@PatchMapping("/{templateId}")
	public ApiResponse<NoteTemplateResponse> update(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long templateId, @Valid @RequestBody final UpdateNoteTemplateRequest request) {
		return ApiResponse.success(NoteTemplateResponse.from(
			templateService.update(viewer.userId(), templateId, request.name(), request.content())));
	}

	@DeleteMapping("/{templateId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal final LoginUser viewer, @PathVariable @Positive final Long templateId) {
		templateService.delete(viewer.userId(), templateId);
	}

	/** 저장하지 않고 자리표시자를 채운 본문을 돌려준다. */
	@GetMapping("/{templateId}/preview")
	public ApiResponse<NoteTemplatePreviewResponse> preview(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long templateId,
		@RequestParam(required = false) final String title,
		@RequestParam(required = false) final String linkedTask,
		@RequestParam(required = false) @Min(0) @Max(100) final Integer progress,
		@RequestParam(required = false) @Min(0) @Max(1440) final Integer durationMinutes,
		@RequestParam(required = false) final Boolean completed) {
		return ApiResponse.success(new NoteTemplatePreviewResponse(
			templateService.preview(viewer.userId(), templateId, title,
				new NoteTemplateWorklogFields(linkedTask, progress, durationMinutes, completed))));
	}

	/** 템플릿으로 개인 노트를 만든다. 생성된 노트는 템플릿의 복사본이다. */
	@PostMapping("/{templateId}/notes")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<NoteResponse> createNote(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long templateId, @Valid @RequestBody final ApplyNoteTemplateRequest request) {
		return ApiResponse.success(NoteResponse.from(templateService.createNoteFromTemplateIdempotent(
			viewer.userId(), request.requestId(), templateId, request.folderId(), request.title(),
			request.worklogFields(), request.content())));
	}
}
