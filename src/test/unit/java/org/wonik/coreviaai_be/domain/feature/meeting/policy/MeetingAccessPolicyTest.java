package org.wonik.coreviaai_be.domain.feature.meeting.policy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.Meeting;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.common.exception.CustomException;

class MeetingAccessPolicyTest {
    private final ProjectAccessPolicy projects = mock(ProjectAccessPolicy.class);
    private final ProjectActionGate gate = mock(ProjectActionGate.class);
    private final ProjectFeatureAssignmentRepository features = mock(ProjectFeatureAssignmentRepository.class);
    private final ProjectMemberRepository members = mock(ProjectMemberRepository.class);
    private final MeetingAccessPolicy policy = new MeetingAccessPolicy(projects, gate, features, members);
    private final Meeting meeting = Meeting.create(1L, "meeting", Instant.EPOCH, null, 2L);

    @BeforeEach
    void setup() {
        when(projects.getVisibleProject(3L, 1L)).thenReturn(mock(Project.class));
        when(features.existsByProjectIdAndFeature(1L, ProjectFeature.MEETING)).thenReturn(true);
        when(members.existsByProjectIdAndUserId(1L, 3L)).thenReturn(true);
    }

    @Test
    void allAllowsEditingAnotherAuthorsMeeting() {
        when(gate.require(3L, 1L, ProjectAction.MEETING_EDIT)).thenReturn(ProjectPermissionScope.ALL);
        assertThatCode(() -> policy.requireEditor(3L, meeting)).doesNotThrowAnyException();
    }

    @Test
    void ownRejectsAnotherAuthorsMeeting() {
        when(gate.require(3L, 1L, ProjectAction.MEETING_EDIT)).thenReturn(ProjectPermissionScope.OWN);
        assertThatThrownBy(() -> policy.requireEditor(3L, meeting)).isInstanceOf(CustomException.class);
    }

    @Test
    void ownAllowsAuthor() {
        final Meeting own = Meeting.create(1L, "meeting", Instant.EPOCH, null, 3L);
        when(gate.require(3L, 1L, ProjectAction.MEETING_EDIT)).thenReturn(ProjectPermissionScope.OWN);
        assertThatCode(() -> policy.requireEditor(3L, own)).doesNotThrowAnyException();
    }

    @Test
    void unknownScopeFailsClosed() {
        assertThatThrownBy(() -> policy.requireEditor(3L, meeting)).isInstanceOf(CustomException.class);
    }
}
