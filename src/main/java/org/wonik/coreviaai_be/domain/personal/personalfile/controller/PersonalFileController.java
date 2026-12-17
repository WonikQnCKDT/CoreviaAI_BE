package org.wonik.coreviaai_be.domain.personal.personalfile.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.wonik.coreviaai_be.common.file.FileCopyRequest;
import org.wonik.coreviaai_be.domain.personal.personalfile.dto.request.CreatePersonalFileFolderRequest;
import org.wonik.coreviaai_be.domain.personal.personalfile.dto.request.MovePersonalFileRequest;
import org.wonik.coreviaai_be.domain.personal.personalfile.dto.request.RenamePersonalFileFolderRequest;
import org.wonik.coreviaai_be.domain.personal.personalfile.dto.response.PersonalFileFolderResponse;
import org.wonik.coreviaai_be.domain.personal.personalfile.dto.response.PersonalFileResponse;
import org.wonik.coreviaai_be.domain.personal.personalfile.service.PersonalFileService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.storage.FileListQuery;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/**
 * 개인 파일(SCRUM-206, Confluence 06-4). 로그인 사용자(시스템 관리자 포함)가 본인 파일만 다룬다.
 * 경로에 사용자 ID를 받지 않고 로그인 주체로 소유자를 정한다.
 */
@RestController
@RequestMapping("/api/me/files")
@RequiredArgsConstructor
public class PersonalFileController {

	private final PersonalFileService fileService;

	/** 검색 q·정렬 sort(latest|oldest)·종류 type·즐겨찾기 favorite(true|false) 조건 목록(SCRUM-207). 조건은 AND다. */
	@GetMapping
	public ApiResponse<CursorPage<PersonalFileResponse>> findPage(
		final AuditActor actor,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size,
		@RequestParam(required = false) final String q,
		@RequestParam(required = false) final String sort,
		@RequestParam(required = false) final String type,
		@RequestParam(required = false) final String favorite
	) {
		return ApiResponse.success(fileService.findPage(actor.userId(), FileListQuery.of(q, sort, type, favorite),
			cursor, size));
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PersonalFileResponse> upload(
		final AuditActor actor,
		@RequestPart("file") final MultipartFile file,
		@RequestParam(value = "folderId", required = false) @Positive final Long folderId
	) {
		return ApiResponse.success(fileService.upload(actor, file, folderId));
	}

	/** 프로젝트 파일을 내 파일로 복사(SCRUM-207). 201, requestId로 멱등. */
	@PostMapping("/copies")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PersonalFileResponse> copy(final AuditActor actor, @RequestBody final FileCopyRequest request) {
		return ApiResponse.success(fileService.copyIdempotent(actor, request));
	}

	@GetMapping("/{fileId}/download")
	public ResponseEntity<InputStreamResource> download(
		final AuditActor actor,
		@PathVariable @Positive final Long fileId
	) {
		final PersonalFileService.Download file = fileService.download(actor, fileId);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(file.contentType()))
			.contentLength(file.sizeBytes())
			.header(HttpHeaders.CONTENT_DISPOSITION,
				ContentDisposition.attachment().filename(file.originalName(), StandardCharsets.UTF_8).build().toString())
			.header("X-Content-Type-Options", "nosniff")
			.body(new InputStreamResource(file.content()));
	}

	@DeleteMapping("/{fileId}")
	public ApiResponse<Void> delete(
		final AuditActor actor,
		@PathVariable @Positive final Long fileId
	) {
		fileService.delete(actor, fileId);
		return ApiResponse.success(null);
	}

	@GetMapping("/folders")
	public ApiResponse<List<PersonalFileFolderResponse>> folders(final AuditActor actor) {
		return ApiResponse.success(fileService.findFolders(actor.userId()));
	}

	@PostMapping("/folders")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PersonalFileFolderResponse> createFolder(
		final AuditActor actor,
		@Valid @RequestBody final CreatePersonalFileFolderRequest request
	) {
		return ApiResponse.success(fileService.createFolder(actor.userId(), request.name(), request.parentId()));
	}

	/** 폴더 이름 바꾸기(SCRUM-207). */
	@PatchMapping("/folders/{folderId}")
	public ApiResponse<PersonalFileFolderResponse> renameFolder(
		final AuditActor actor,
		@PathVariable @Positive final Long folderId,
		@RequestBody final RenamePersonalFileFolderRequest request
	) {
		return ApiResponse.success(fileService.renameFolder(actor.userId(), folderId, request.name()));
	}

	/** 폴더 삭제(SCRUM-207). 안의 파일은 폴더 없음으로 옮긴다. 204. */
	@DeleteMapping("/folders/{folderId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteFolder(final AuditActor actor, @PathVariable @Positive final Long folderId) {
		fileService.deleteFolder(actor, folderId);
	}

	@PatchMapping("/{fileId}/folder")
	public ApiResponse<PersonalFileResponse> move(
		final AuditActor actor,
		@PathVariable @Positive final Long fileId,
		@Valid @RequestBody final MovePersonalFileRequest request
	) {
		return ApiResponse.success(fileService.move(actor.userId(), fileId, request.folderId()));
	}

	/** 즐겨찾기 켜기(SCRUM-207). 본인 파일만, 멱등, 204. */
	@PutMapping("/{fileId}/favorite")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void addFavorite(final AuditActor actor, @PathVariable @Positive final Long fileId) {
		fileService.addFavorite(actor.userId(), fileId);
	}

	/** 즐겨찾기 끄기. 없던 즐겨찾기여도 204. */
	@DeleteMapping("/{fileId}/favorite")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removeFavorite(final AuditActor actor, @PathVariable @Positive final Long fileId) {
		fileService.removeFavorite(actor.userId(), fileId);
	}
}
