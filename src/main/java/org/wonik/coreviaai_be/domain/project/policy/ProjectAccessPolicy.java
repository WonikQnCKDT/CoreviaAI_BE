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
 * 프로젝트 자원 단위 접근 권한 판정.
 *
 * 프로젝트 공개 범위에 따른 조회 권한과
 * PM의 관리 권한을 구분한다.
 */
@Component
@RequiredArgsConstructor
public class ProjectAccessPolicy {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final ProjectVisibilityPolicy visibilityPolicy;
    private final ExternalAccountProjectRepository externalAccountProjectRepository;

    public User getViewer(final Long viewerId) {

        return userRepository.findById(viewerId)
                .orElseThrow(() ->
                        new CustomException(
                                ErrorCode.USER_NOT_FOUND));
    }

    public Project getVisibleProject(
            final Long viewerId,
            final Long projectId) {

        final Project project =
                projectRepository.findById(projectId)
                        .orElseThrow(() ->
                                new CustomException(
                                        ErrorCode.PROJECT_NOT_FOUND));

        return requireVisible(viewerId, project);
    }

    public Project getPmProjectForDeletion(
            final Long userId,
            final Long projectId) {

        final Project project =
                projectRepository.findByIdForUpdate(projectId)
                        .orElseThrow(() ->
                                new CustomException(
                                        ErrorCode.PROJECT_NOT_FOUND));

        return requirePm(
                userId,
                requireVisible(userId, project));
    }

    public Project getManagedProject(
            final Long userId,
            final Long projectId) {

        return requireWritable(
                requirePm(
                        userId,
                        getVisibleProject(userId, projectId)));
    }

    public Project getManagedProjectForUpdate(
            final Long userId,
            final Long projectId) {

        final Project project =
                projectRepository.findByIdForUpdate(projectId)
                        .orElseThrow(() ->
                                new CustomException(
                                        ErrorCode.PROJECT_NOT_FOUND));

        return requireWritable(
                requirePm(
                        userId,
                        requireVisible(userId, project)));
    }

    public Project requireWritable(final Project project) {

        if (project.getArchivedAt() != null) {

            throw new CustomException(
                    ErrorCode.PROJECT_ARCHIVED_READ_ONLY);
        }

        return project;
    }

    public boolean isPm(
            final Long userId,
            final Long projectId) {

        return memberRepository
                .existsByProjectIdAndUserIdAndActor(
                        projectId,
                        userId,
                        ProjectActor.PM);
    }

    /**
     * 실제 등록된 프로젝트 구성원 여부.
     *
     * 프로젝트 공개 범위와는 별개의 판정이다.
     */
    public boolean isMember(
            final Long userId,
            final Long projectId) {

        return memberRepository
                .existsByProjectIdAndUserId(
                        projectId,
                        userId);
    }

    /**
     * AI 리스크 상세 정보 조회 권한.
     *
     * 일반 사내 사용자는 기존 프로젝트 공개
     * 범위에 따라 상세 정보를 조회할 수 있다.
     *
     * COMPANY: 전사 공개
     * DEPARTMENT: 부서 공개
     * MEMBERS_ONLY: 멤버 공개
     *
     * 외부 계정 및 경영진의 상세 정보 제한은 유지한다.
     */
    public boolean canViewRiskDetails(
            final Long viewerId,
            final Long projectId) {

        final User viewer = getViewer(viewerId);

        if (!isRiskDetailViewer(viewer)) {
            return false;
        }

        return projectRepository.findById(projectId)
                .map(project -> isVisibleTo(viewer, project))
                .orElse(false);
    }

    /**
     * 프로젝트 가시성 및 AI 리스크 상세 정보
     * 조회 권한을 검증한다.
     */
    public Project requireRiskDetails(
            final Long viewerId,
            final Long projectId) {

        final Project project =
                getVisibleProject(viewerId, projectId);

        final User viewer = getViewer(viewerId);

        if (!isRiskDetailViewer(viewer)) {

            throw new CustomException(
                    ErrorCode.PROJECT_ACTION_FORBIDDEN);
        }

        return project;
    }

    /**
     * AI 리스크 상세 정보를 조회할 수 있는
     * 계정 유형인지 확인한다.
     */
    private boolean isRiskDetailViewer(final User viewer) {

        return !viewer.isExternal()
                && viewer.getSystemRole() == SystemRole.USER;
    }

    /**
     * 예외 없이 프로젝트 가시성을 판정한다.
     */
    public boolean isVisibleTo(
            final User viewer,
            final Project project) {

        return project.getDeletedAt() == null
                && canView(viewer, project);
    }

    private Project requireVisible(
            final Long viewerId,
            final Project project) {

        if (project.getDeletedAt() != null
                || !canView(
                        getViewer(viewerId),
                        project)) {

            throw new CustomException(
                    ErrorCode.PROJECT_NOT_FOUND);
        }

        return project;
    }

    private Project requirePm(
            final Long userId,
            final Project project) {

        if (!isPm(userId, project.getId())) {

            throw new CustomException(
                    ErrorCode.PROJECT_PM_ONLY);
        }

        return project;
    }

    private boolean canView(
            final User viewer,
            final Project project) {

        if (viewer.isExternal()) {

            return externalAccountProjectRepository
                    .existsByUserIdAndProjectId(
                            viewer.getId(),
                            project.getId());
        }

        if (viewer.getSystemRole()
                == SystemRole.EXECUTIVE) {

            return visibilityPolicy.canExecutiveView(
                    visibilityPolicy.executiveScope(
                            viewer.getDepartmentId()),
                    project);
        }

        return visibilityPolicy.canUserView(
                viewer.getId(),
                viewer.getDepartmentId(),
                project);
    }
}