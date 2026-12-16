package org.wonik.coreviaai_be.domain.project.policy;

import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;
import org.wonik.global.user.repository.ExternalAccountProjectRepository;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 자원 단위 접근 판정. 조회 API와 변경 API가 같은 기준을 쓰도록 한 곳에 둔다.
 * <ul>
 *   <li>볼 수 없는 프로젝트는 없는 프로젝트와 구분하지 않고 404(존재 비노출, 요구사항 명세서 3.2 공개 범위)</li>
 *   <li>볼 수는 있지만 PM이 아니면 403(3.3 권한 매트릭스: 멤버·역할 변경은 PM만, 경영진은 읽기 전용).
 *       PM은 복수일 수 있어 PM 역할 멤버인지로 판정한다(FR-PRJ-04).</li>
 * </ul>
 * 시스템 관리자는 보안 설정에서 /api/projects/**가 이미 차단되므로 여기서 다루지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ProjectAccessPolicy {

	private final ProjectRepository projectRepository;
	private final ProjectMemberRepository memberRepository;
	private final UserRepository userRepository;
	private final ProjectVisibilityPolicy visibilityPolicy;
	private final ExternalAccountProjectRepository externalAccountProjectRepository;

	/** 사용자는 삭제하지 않고 비활성화하므로(FR-ADM-02) 유효한 세션의 사용자는 항상 있다. 없으면 비정상 상태라 USER_NOT_FOUND로 끝낸다. */
	public User getViewer(final Long viewerId) {
		return userRepository.findById(viewerId)
			.orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
	}

	public Project getVisibleProject(final Long viewerId, final Long projectId) {
		final Project project = projectRepository.findById(projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		return requireVisible(viewerId, project);
	}

	/** PM 삭제(FR-PRJ-18)는 보관 중 프로젝트도 허용하므로 읽기 전용 판정을 거치지 않는다. 행을 잠근다. */
	public Project getPmProjectForDeletion(final Long userId, final Long projectId) {
		final Project project = projectRepository.findByIdForUpdate(projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		return requirePm(userId, requireVisible(userId, project));
	}

	/** PM 중 한 명만 다룰 수 있는 프로젝트(멤버 초대·역할 변경·제외). */
	public Project getManagedProject(final Long userId, final Long projectId) {
		return requireWritable(requirePm(userId, getVisibleProject(userId, projectId)));
	}

	/**
	 * getManagedProject와 같지만 프로젝트 행을 잠근다. PM 구성(추가·해제·PM 제외)이 바뀔 수 있는 변경에 쓴다.
	 * 같은 프로젝트의 PM 변경을 차례로 처리해 PM이 0명이 되는 경쟁 상태를 막는다.
	 */
	public Project getManagedProjectForUpdate(final Long userId, final Long projectId) {
		final Project project = projectRepository.findByIdForUpdate(projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		return requireWritable(requirePm(userId, requireVisible(userId, project)));
	}

	/** All PM-managed writes are denied while a project is archived; restore has its own explicit path. */
	public Project requireWritable(final Project project) {
		if (project.getArchivedAt() != null) {
			throw new CustomException(ErrorCode.PROJECT_ARCHIVED_READ_ONLY);
		}
		return project;
	}

	public boolean isPm(final Long userId, final Long projectId) {
		return memberRepository.existsByProjectIdAndUserIdAndActor(projectId, userId, ProjectActor.PM);
	}

	/** 예외 없이 열람 가능 여부만 본다(삭제된 프로젝트는 false). 목록에서 프로젝트별로 거를 때 쓴다. */
	public boolean isVisibleTo(final User viewer, final Project project) {
		return project.getDeletedAt() == null && canView(viewer, project);
	}

	private Project requireVisible(final Long viewerId, final Project project) {
		if (project.getDeletedAt() != null || !canView(getViewer(viewerId), project)) {
			throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
		}
		return project;
	}

	private Project requirePm(final Long userId, final Project project) {
		if (!isPm(userId, project.getId())) {
			throw new CustomException(ErrorCode.PROJECT_PM_ONLY);
		}
		return project;
	}

	private boolean canView(final User viewer, final Project project) {
		if (viewer.isExternal()) {
			return externalAccountProjectRepository.existsByUserIdAndProjectId(viewer.getId(), project.getId());
		}
		if (viewer.getSystemRole() == SystemRole.EXECUTIVE) {
			return visibilityPolicy.canExecutiveView(visibilityPolicy.executiveScope(viewer.getDepartmentId()), project);
		}
		return visibilityPolicy.canUserView(viewer.getId(), viewer.getDepartmentId(), project);
	}
}
