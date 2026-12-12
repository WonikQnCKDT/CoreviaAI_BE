package org.wonik.coreviaai_be.domain.note.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.note.entity.Note;
import org.wonik.coreviaai_be.domain.note.entity.NoteShare;
import org.wonik.coreviaai_be.domain.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.global.common.exception.CustomException;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.note.repository.NoteShareRepository;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.policy.ProjectVisibilityPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 노트 접근 판정(FR-PSN-05, NFR-05). 기본 거부: 소유자이거나 유효한 직접 공유가 있거나
 * 프로젝트 공유 범위에 포함된 활성 사용자만 읽을 수 있다. 프로젝트 노트는 프로젝트의 공개 범위 정책을 따른다.
 * 개인 노트는 소유자만 쓰고, 프로젝트 노트는 ProjectActionGate의 행위 범위를 따른다. 판정은 요청마다 다시 수행한다.
 */
@Component
@RequiredArgsConstructor
public class NoteAccessPolicy {

	private final NoteShareRepository shareRepository;
	private final NoteFolderRepository folderRepository;
	private final ProjectActionGate projectActionGate;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final UserRepository userRepository;
	private final ProjectRepository projectRepository;
	private final ProjectVisibilityPolicy projectVisibilityPolicy;

	/** 회사 소유 노트는 개인 노트 API로 소유하거나 읽지 않는다. 지식 허브 API로만 다룬다. */
	public boolean isOwner(final Note note, final Long userId) {
		return note.isPersonal() && note.getUserId().equals(userId);
	}

	/** 소유자이거나, 권한 범위 안의 유효한 공유가 있고 본인이 활성 사용자일 때 true. */
	@Transactional(readOnly = true)
	public boolean canRead(final Note note, final Long userId) {
		if (!note.isPersonal()) return false;
		final Long projectId = note.getFolderId() == null ? null
			: folderRepository.findById(note.getFolderId()).map(NoteFolder::getProjectId).orElse(null);
		if (projectId == null && isOwner(note, userId)) return true;
		final User viewer = userRepository.findById(userId).filter(User::isActive).orElse(null);
		if (viewer == null) return false;
		if (projectId != null) {
			return featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.NOTE)
				&& shareRepository.existsByNoteIdAndShareTypeAndTargetId(note.getId(), NoteShareType.PROJECT, projectId)
				&& projectRepository.findById(projectId).filter(project -> canViewProject(viewer, project)).isPresent();
		}
		if (shareRepository.existsByNoteIdAndShareTypeAndTargetId(note.getId(), NoteShareType.USER, userId)) return true;
		return shareRepository.findAllByNoteIdAndShareType(note.getId(), NoteShareType.PROJECT).stream()
			.map(share -> projectRepository.findById(share.getTargetId()).orElse(null))
			.anyMatch(project -> project != null && canViewProject(viewer, project));
	}
	/** 프로젝트의 NOTE_EDIT 범위에 따라 공유 프로젝트 노트를 편집기로 연다. */
	public boolean isReadOnlyFor(final Note note, final Long userId) {
		final Long projectId = note.getFolderId() == null ? null
			: folderRepository.findById(note.getFolderId()).map(NoteFolder::getProjectId).orElse(null);
		if (projectId == null) return !isOwner(note, userId);
		if (!shareRepository.existsByNoteIdAndShareTypeAndTargetId(note.getId(), NoteShareType.PROJECT, projectId)) return true;
		try {
			final ProjectPermissionScope scope = projectActionGate.require(userId, projectId, ProjectAction.NOTE_EDIT);
			return scope == ProjectPermissionScope.NONE || (scope == ProjectPermissionScope.OWN && !note.getUserId().equals(userId));
		} catch (final CustomException denied) {
			return true;
		}
	}

	public boolean isActiveUser(final Long userId) {
		return userRepository.findById(userId).map(User::isActive).orElse(false);
	}

	/** 사용자가 프로젝트를 볼 수 있는지(경영진은 소속 범위 기준). 노트 공유 대상 이름 노출 판정에도 쓴다. */
	public boolean canViewProject(final User viewer, final Project project) {
		if (viewer.getSystemRole() == SystemRole.EXECUTIVE) {
			return projectVisibilityPolicy.canExecutiveView(
				projectVisibilityPolicy.executiveScope(viewer.getDepartmentId()), project);
		}
		return projectVisibilityPolicy.canUserView(viewer.getId(), viewer.getDepartmentId(), project);
	}
}
