package org.wonik.coreviaai_be.domain.project.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.organization.department.repository.DepartmentRepository;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;
import org.wonik.coreviaai_be.domain.project.repository.ProjectDepartmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;
import org.wonik.global.user.repository.ExternalAccountProjectRepository;

class ProjectAccessPolicyTest {

    private static final Long USER_ID = 1L;
    private static final Long PROJECT_ID = 10L;
    private static final Long DEPARTMENT_ID = 3L;

    private ProjectRepository projects;
    private ProjectMemberRepository members;
    private ProjectDepartmentRepository projectDepartments;
    private DepartmentRepository departments;

    private UserRepository users;
    private ExternalAccountProjectRepository externalProjects;

    private ProjectAccessPolicy policy;

    private User viewer;
    private Project project;

    @BeforeEach
    void setUp() {

        projects = mock(ProjectRepository.class);
        members = mock(ProjectMemberRepository.class);

        projectDepartments =
                mock(ProjectDepartmentRepository.class);

        departments =
                mock(DepartmentRepository.class);

        users = mock(UserRepository.class);

        externalProjects =
                mock(ExternalAccountProjectRepository.class);

        viewer = mock(User.class);
        project = mock(Project.class);

        ProjectVisibilityPolicy visibility =
                new ProjectVisibilityPolicy(
                        members,
                        projectDepartments,
                        departments);

        policy = new ProjectAccessPolicy(
                projects,
                members,
                users,
                visibility,
                externalProjects);

        when(users.findById(USER_ID))
                .thenReturn(Optional.of(viewer));

        when(viewer.getId())
                .thenReturn(USER_ID);

        when(viewer.getSystemRole())
                .thenReturn(SystemRole.USER);

        when(viewer.getDepartmentId())
                .thenReturn(DEPARTMENT_ID);

        when(project.getId())
                .thenReturn(PROJECT_ID);

        when(projects.findById(PROJECT_ID))
                .thenReturn(Optional.of(project));
    }

    @Test
    void allowsCompanyPublicProjectForNonMember() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.COMPANY);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isTrue();

        assertThat(policy.requireRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isSameAs(project);
    }

    @Test
    void allowsDepartmentPublicProjectForDepartmentUser() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.DEPARTMENT);

        when(projectDepartments
                .existsByProjectIdAndDepartmentIdIn(
                        PROJECT_ID,
                        Set.of(DEPARTMENT_ID)))
                .thenReturn(true);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isTrue();

        assertThat(policy.requireRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isSameAs(project);
    }

    @Test
    void allowsDepartmentPublicProjectForMember() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.DEPARTMENT);

        when(members.existsByProjectIdAndUserId(
                PROJECT_ID,
                USER_ID))
                .thenReturn(true);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isTrue();
    }

    @Test
    void deniesDepartmentPublicProjectForOtherDepartmentNonMember() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.DEPARTMENT);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isFalse();

        assertThatThrownBy(() ->
                policy.requireRiskDetails(
                        USER_ID,
                        PROJECT_ID))
                .isInstanceOf(CustomException.class)
                .extracting(error ->
                        ((CustomException) error)
                                .getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void allowsMembersOnlyProjectForMember() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.MEMBERS_ONLY);

        when(members.existsByProjectIdAndUserId(
                PROJECT_ID,
                USER_ID))
                .thenReturn(true);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isTrue();
    }

    @Test
    void deniesMembersOnlyProjectForNonMember() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.MEMBERS_ONLY);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isFalse();

        assertThatThrownBy(() ->
                policy.requireRiskDetails(
                        USER_ID,
                        PROJECT_ID))
                .isInstanceOf(CustomException.class)
                .extracting(error ->
                        ((CustomException) error)
                                .getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void deniesExternalAccountDetailedRiskAccess() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.COMPANY);

        when(viewer.isExternal())
                .thenReturn(true);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isFalse();
    }

    @Test
    void preservesExecutiveDetailedRiskRestriction() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.COMPANY);

        when(viewer.getSystemRole())
                .thenReturn(SystemRole.EXECUTIVE);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isFalse();
    }

    @Test
    void preservesPmOnlyManagementPermission() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.COMPANY);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isTrue();

        assertThatThrownBy(() ->
                policy.getManagedProject(
                        USER_ID,
                        PROJECT_ID))
                .isInstanceOf(CustomException.class)
                .extracting(error ->
                        ((CustomException) error)
                                .getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_PM_ONLY);
    }

    @Test
    void allowsPmManagement() {

        when(project.getVisibility())
                .thenReturn(ProjectVisibility.MEMBERS_ONLY);

        when(members.existsByProjectIdAndUserId(
                PROJECT_ID,
                USER_ID))
                .thenReturn(true);

        when(members.existsByProjectIdAndUserIdAndActor(
                PROJECT_ID,
                USER_ID,
                ProjectActor.PM))
                .thenReturn(true);

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isTrue();

        assertThat(policy.getManagedProject(
                USER_ID,
                PROJECT_ID))
                .isSameAs(project);
    }

    @Test
    void deniesMissingProject() {

        when(projects.findById(PROJECT_ID))
                .thenReturn(Optional.empty());

        assertThat(policy.canViewRiskDetails(
                USER_ID,
                PROJECT_ID))
                .isFalse();
    }
}