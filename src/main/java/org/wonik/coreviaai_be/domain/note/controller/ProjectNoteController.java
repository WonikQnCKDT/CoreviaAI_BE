package org.wonik.coreviaai_be.domain.note.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.note.dto.request.CreateNoteRequest;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.note.repository.NoteShareRepository;
import org.wonik.coreviaai_be.domain.note.service.NoteService;
import org.wonik.coreviaai_be.domain.note.service.NoteShareService;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

/** 프로젝트 노트(FR-PSN-05). 프로젝트 범위 가시성은 ProjectAccessPolicy와 NoteAccessPolicy에서 매번 판정한다. */
@RestController
@RequestMapping("/api/projects/{projectId}/notes")
@RequiredArgsConstructor
public class ProjectNoteController {

	private final ProjectAccessPolicy projectAccessPolicy;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectMemberRepository memberRepository;
	private final NoteShareRepository shareRepository;
	private final NoteService noteService;
	private final NoteShareService shareService;

	@GetMapping
	public ApiResponse<List<Long>> list(@AuthenticationPrincipal final LoginUser viewer,
		@PathVariable @Positive final Long projectId) {
		requireNotesEnabled(viewer.userId(), projectId);
		return ApiResponse.success(shareRepository
			.findAllByShareTypeAndTargetIdOrderByIdAsc(NoteShareType.PROJECT, projectId)
			.stream().map(share -> share.getNoteId()).toList());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	public ApiResponse<Long> create(@AuthenticationPrincipal final LoginUser viewer,
		final AuditActor actor, @PathVariable @Positive final Long projectId,
		@Valid @RequestBody final CreateNoteRequest request) {
		requireNotesEnabled(viewer.userId(), projectId);
		if (!memberRepository.existsByProjectIdAndUserId(projectId, viewer.userId())) {
			throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
		}
		final var note = noteService.createNote(viewer.userId(), null, request.title(), request.content());
		shareService.share(actor, viewer.userId(), note.getId(), NoteShareType.PROJECT, projectId);
		return ApiResponse.success(note.getId());
	}

	private void requireNotesEnabled(final Long viewerId, final Long projectId) {
		projectAccessPolicy.getVisibleProject(viewerId, projectId);
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.NOTE)) {
			throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
		}
	}
}