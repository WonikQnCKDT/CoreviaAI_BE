package org.wonik.coreviaai_be.domain.feature.board.controller;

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
import org.wonik.coreviaai_be.domain.feature.board.dto.request.SaveBoardPostRequest;
import org.wonik.coreviaai_be.domain.feature.board.dto.request.UpdateBoardPostRequest;
import org.wonik.coreviaai_be.domain.feature.board.dto.response.BoardPostResponse;
import org.wonik.coreviaai_be.domain.feature.board.service.BoardPostService;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 프로젝트 게시판 공지·자료(FR-DOC-04). */
@RestController
@RequestMapping("/api/projects/{projectId}/posts")
@RequiredArgsConstructor
public class BoardPostController {

	private final BoardPostService boardPostService;

	@GetMapping
	public ApiResponse<CursorPage<BoardPostResponse>> findPage(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@RequestParam(required = false) final String cursor,
		@RequestParam(defaultValue = "20") @Min(1) @Max(CursorPageRequest.MAX_SIZE) final int size
	) {
		return ApiResponse.success(boardPostService.findPage(viewer.userId(), projectId, cursor, size)
			.map(BoardPostResponse::from));
	}

	@GetMapping("/{postId}")
	public ApiResponse<BoardPostResponse> get(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long postId
	) {
		return ApiResponse.success(BoardPostResponse.from(boardPostService.get(viewer.userId(), projectId, postId)));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<BoardPostResponse> create(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@Valid @RequestBody final SaveBoardPostRequest request
	) {
		return ApiResponse.success(BoardPostResponse.from(
			boardPostService.createIdempotent(viewer.userId(), request.requestId(), projectId, request.toCommand())));
	}

	@PatchMapping("/{postId}")
	public ApiResponse<BoardPostResponse> update(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long postId,
		@Valid @RequestBody final UpdateBoardPostRequest request
	) {
		return ApiResponse.success(BoardPostResponse.from(
			boardPostService.update(viewer.userId(), projectId, postId, request.version(), request.toCommand())));
	}

	@DeleteMapping("/{postId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(
		@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId,
		@PathVariable @Positive final Long postId
	) {
		boardPostService.delete(viewer.userId(), projectId, postId);
	}
}
