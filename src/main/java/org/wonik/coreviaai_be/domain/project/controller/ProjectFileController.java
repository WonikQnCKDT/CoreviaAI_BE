package org.wonik.coreviaai_be.domain.project.controller;

import java.nio.charset.StandardCharsets;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.wonik.coreviaai_be.domain.project.dto.request.CreateFileFolderRequest;
import org.wonik.coreviaai_be.domain.project.dto.request.MoveProjectFileRequest;
import org.wonik.coreviaai_be.domain.project.dto.response.FileFolderResponse;
import org.wonik.coreviaai_be.domain.project.dto.response.ProjectFileResponse;
import org.wonik.coreviaai_be.domain.project.service.ProjectFileService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import java.util.UUID;

/**
 * 프로젝트 파일(FR-DOC-09). 올리기·목록·받기는 프로젝트 멤버, 삭제는 올린 사람 또는 PM.
 */
@RestController
@RequestMapping("/api/projects/{projectId}/files")
@RequiredArgsConstructor
public class ProjectFileController {

	private final ProjectFileService fileService;

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ApiResponse<ProjectFileResponse> upload(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@RequestParam("requestId") final UUID requestId,
		@RequestPart("file") final MultipartFile file
	) {
		return ApiResponse.success(ProjectFileResponse.from(fileService.uploadIdempotent(actor, requestId, projectId, file)));
	}

	@GetMapping
	public ApiResponse<CursorPage<ProjectFileResponse>> findPage(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(fileService.findPage(actor.userId(), projectId, CursorPageRequest.of(cursor, size))
			.map(file -> ProjectFileResponse.from(file)));
	}

	@GetMapping("/{fileId}/download")
	public ResponseEntity<InputStreamResource> download(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long fileId
	) {
		final ProjectFileService.Download file = fileService.download(actor, projectId, fileId);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(file.contentType()))
			.contentLength(file.sizeBytes())
			.header(HttpHeaders.CONTENT_DISPOSITION,
				ContentDisposition.attachment().filename(file.originalName(), StandardCharsets.UTF_8).build().toString())
			.header("X-Content-Type-Options", "nosniff")
			.body(new InputStreamResource(file.content()));
	}

	@GetMapping("/folders")
	public ApiResponse<java.util.List<FileFolderResponse>> folders(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId
	) {
		return ApiResponse.success(fileService.findFolders(actor.userId(), projectId).stream()
			.map(folder -> FileFolderResponse.from(folder))
			.toList());
	}

	@PostMapping("/folders")
	public ApiResponse<FileFolderResponse> createFolder(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final CreateFileFolderRequest request
	) {
		return ApiResponse.success(FileFolderResponse.from(fileService.createFolderIdempotent(actor, request.requestId(), projectId, request)));
	}

	@PatchMapping("/{fileId}/folder")
	public ApiResponse<ProjectFileResponse> move(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long fileId,
		@RequestBody final MoveProjectFileRequest request
	) {
		return ApiResponse.success(ProjectFileResponse.from(fileService.move(actor, projectId, fileId, request.folderId())));
	}

	@DeleteMapping("/{fileId}")
	public ApiResponse<Void> delete(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long fileId
	) {
		fileService.delete(actor, projectId, fileId);
		return ApiResponse.success(null);
	}
}
