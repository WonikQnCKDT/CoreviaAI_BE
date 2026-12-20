package org.wonik.coreviaai_be.domain.feature.note.controller;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.wonik.coreviaai_be.domain.feature.note.dto.request.CreatePersonalNoteRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.UpdateNoteRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteCalendarItemResponse;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteResponse;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.NoteSummaryResponse;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteExportResult;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 개인 노트(FR-PSN-05). 본인 노트만 다루며 Markdown 내보내기를 제공한다. */
@RestController
@RequestMapping("/api/me/notes")
@RequiredArgsConstructor
public class NoteController {

	private static final MediaType MARKDOWN = MediaType.parseMediaType("text/markdown;charset=UTF-8");

	private final NoteService noteService;

	@GetMapping
	public ApiResponse<CursorPage<NoteSummaryResponse>> list(@AuthenticationPrincipal final LoginUser viewer,
		@RequestParam(required = false) final Long folderId,
		@RequestParam(required = false) final NoteTag tag,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size) {
		final CursorPageRequest page = CursorPageRequest.of(cursor, size);
		return ApiResponse.success(noteService.listNotes(viewer.userId(), folderId, tag, page)
			.map(NoteSummaryResponse::from));
	}

	@GetMapping("/calendar")
	public ApiResponse<List<NoteCalendarItemResponse>> calendar(@AuthenticationPrincipal final LoginUser viewer,
		@RequestParam final LocalDate from, @RequestParam final LocalDate to) {
		return ApiResponse.success(noteService.listCalendarNotes(viewer.userId(), from, to).stream()
			.map(NoteCalendarItemResponse::from).toList());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<NoteResponse> create(@AuthenticationPrincipal final LoginUser viewer,
		@Valid @RequestBody final CreatePersonalNoteRequest request) {
		return ApiResponse.success(NoteResponse.from(noteService.createPersonalNoteIdempotent(viewer.userId(),
			request.requestId(), request.folderId(), request.title(), request.content(), request.calendarDate(), request.tag())));
	}

	@GetMapping("/{noteId}")
	public ApiResponse<NoteResponse> get(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId) {
		return ApiResponse.success(NoteResponse.from(noteService.getNote(viewer.userId(), noteId)));
	}

	@PatchMapping("/{noteId}")
	public ApiResponse<NoteResponse> update(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId, @Valid @RequestBody final UpdateNoteRequest request) {
		return ApiResponse.success(NoteResponse.from(noteService.updateNote(
			viewer.userId(), noteId, request.title(), request.content(), request.folderId(), request.tags(),
			request.calendarDateProvided(), request.calendarDateValue())));
	}

	@DeleteMapping("/{noteId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal final LoginUser viewer, @PathVariable @Positive final Long noteId) {
		noteService.deleteNote(viewer.userId(), noteId);
	}

	@GetMapping("/{noteId}/export")
	public ResponseEntity<String> export(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long noteId) {
		final NoteExportResult result = noteService.exportMarkdown(viewer.userId(), noteId);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION,
				ContentDisposition.attachment().filename(result.fileName(), StandardCharsets.UTF_8).build().toString())
			.contentType(MARKDOWN)
			.body(result.markdown());
	}
}
