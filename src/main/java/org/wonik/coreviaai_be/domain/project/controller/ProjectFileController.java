package org.wonik.coreviaai_be.domain.project.controller;

import java.nio.charset.StandardCharsets;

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
import org.wonik.coreviaai_be.domain.project.dto.request.CreateFileFolderRequest;
import org.wonik.coreviaai_be.domain.project.dto.request.MoveProjectFileRequest;
import org.wonik.coreviaai_be.domain.project.dto.request.RenameFileFolderRequest;
import org.wonik.coreviaai_be.domain.project.dto.response.FileFolderResponse;
import org.wonik.coreviaai_be.domain.project.dto.response.ProjectFileResponse;
import org.wonik.coreviaai_be.domain.project.service.ProjectFileService;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectFileItem;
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

	/** 다른 프로젝트 파일·내 파일을 이 프로젝트로 복사(SCRUM-207). 201, requestId로 멱등. */
	@PostMapping("/copies")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<ProjectFileResponse> copy(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@RequestBody final FileCopyRequest request
	) {
		return ApiResponse.success(ProjectFileResponse.from(fileService.copyIdempotent(actor, projectId, request), false));
	}

	/** 검색 q·정렬 sort(latest|oldest)·종류 type·즐겨찾기 favorite(true|false) 조건 목록(SCRUM-207). 조건은 AND다. */
	@GetMapping
	public ApiResponse<CursorPage<ProjectFileResponse>> findPage(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "" + CursorPageRequest.DEFAULT_SIZE)
		@Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size,
		@RequestParam(required = false) final String q,
		@RequestParam(required = false) final String sort,
		@RequestParam(required = false) final String type,
		@RequestParam(required = false) final String favorite
	) {
		final FileListQuery query = FileListQuery.of(q, sort, type, favorite);
		return ApiResponse.success(fileService.findPage(actor.userId(), projectId, query, cursor, size)
			.map(item -> ProjectFileResponse.from(item.file(), item.favorite())));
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

	/** 폴더 이름 바꾸기(SCRUM-207). 같은 이름 재전송도 같은 결과(멱등). */
	@PatchMapping("/folders/{folderId}")
	public ApiResponse<FileFolderResponse> renameFolder(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long folderId,
		@RequestBody final RenameFileFolderRequest request
	) {
		return ApiResponse.success(FileFolderResponse.from(
			fileService.renameFolder(actor, projectId, folderId, request.name())));
	}

	/** 폴더 삭제(SCRUM-207). 안의 파일은 폴더 없음으로 옮긴다. 204. */
	@DeleteMapping("/folders/{folderId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteFolder(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long folderId
	) {
		fileService.deleteFolder(actor, projectId, folderId);
	}

	@PatchMapping("/{fileId}/folder")
	public ApiResponse<ProjectFileResponse> move(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long fileId,
		@RequestBody final MoveProjectFileRequest request
	) {
		final ProjectFileItem moved = fileService.move(actor, projectId, fileId, request.folderId());
		return ApiResponse.success(ProjectFileResponse.from(moved.file(), moved.favorite()));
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

	/** 즐겨찾기 켜기(SCRUM-207). 사람별·멱등, 204. */
	@PutMapping("/{fileId}/favorite")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void addFavorite(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long fileId
	) {
		fileService.addFavorite(actor.userId(), projectId, fileId);
	}

	/** 즐겨찾기 끄기. 없던 즐겨찾기여도 204. */
	@DeleteMapping("/{fileId}/favorite")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removeFavorite(
		final AuditActor actor,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long fileId
	) {
		fileService.removeFavorite(actor.userId(), projectId, fileId);
	}
}
