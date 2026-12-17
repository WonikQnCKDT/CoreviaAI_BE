package org.wonik.coreviaai_be.domain.management.worklog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.service.ProjectActivityRecorder;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.entity.User;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;

class WorklogServiceTest {

	private static WorklogService newService(final WorklogRepository repository, final EntityManager em) {
		return new WorklogService(repository, em, mock(ProjectAccessPolicy.class),
			mock(ProjectMemberRepository.class), mock(ProjectFeatureAssignmentRepository.class), mock(ProjectActivityRecorder.class));
	}

	@Test
	void failedOwnerLockReturnsConflictWithoutWritingOrExposingDatabaseDetails() {
		for (final RuntimeException failure : List.of(new LockTimeoutException("private lock details"),
			new PessimisticLockException("private lock details"))) {
			final WorklogRepository repository = mock(WorklogRepository.class);
			final EntityManager entityManager = mock(EntityManager.class);
			when(entityManager.find(User.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenThrow(failure);
			final WorklogService service = newService(repository, entityManager);
			final CustomException error = catchThrowableOfType(CustomException.class,
				() -> service.upsert(7L, LocalDate.of(2026, 11, 23), "private content", null));
			assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
			assertThat(error.getErrorCode().getStatus()).isEqualTo(409);
			assertThat(error.getCause()).isSameAs(failure);
			assertThat(error.getResponse()).isNull();
			assertThat(error.getMessage()).doesNotContain("private lock details", "private content");
			verifyNoInteractions(repository);
		}
	}

	@Test
	void missingOwnerDoesNotCreateAnOrphanWorklog() {
		final WorklogRepository repository = mock(WorklogRepository.class);
		final WorklogService service = newService(repository, mock(EntityManager.class));
		final CustomException error = catchThrowableOfType(CustomException.class,
			() -> service.upsert(7L, LocalDate.of(2026, 11, 23), "content", null));
		assertThat(error.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
		verifyNoInteractions(repository);
	}

	@Test
	void projectNoteRequiresMembershipAndEnabledNoteFeature() {
		final WorklogRepository repository = mock(WorklogRepository.class);
		final ProjectAccessPolicy projects = mock(ProjectAccessPolicy.class);
		final ProjectMemberRepository members = mock(ProjectMemberRepository.class);
		final ProjectFeatureAssignmentRepository features = mock(ProjectFeatureAssignmentRepository.class);
		final EntityManager entityManager = mock(EntityManager.class);
		final WorklogService service = new WorklogService(repository, entityManager, projects, members, features, mock(ProjectActivityRecorder.class));
		when(entityManager.find(User.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(mock(User.class));

		when(members.existsByProjectIdAndUserId(3L, 7L)).thenReturn(false);
		final CustomException notMember = catchThrowableOfType(CustomException.class,
			() -> service.upsert(7L, LocalDate.of(2026, 11, 23), "노트", 3L));
		assertThat(notMember.getErrorCode()).isEqualTo(ErrorCode.PROJECT_ACTION_FORBIDDEN);

		when(members.existsByProjectIdAndUserId(3L, 7L)).thenReturn(true);
		when(features.existsByProjectIdAndFeature(3L, ProjectFeature.NOTE)).thenReturn(false);
		final CustomException disabled = catchThrowableOfType(CustomException.class,
			() -> service.upsert(7L, LocalDate.of(2026, 11, 23), "노트", 3L));
		assertThat(disabled.getErrorCode()).isEqualTo(ErrorCode.FEATURE_DISABLED);
		verify(repository, never()).save(any());
	}

	@Test
	void personalWorklogDoesNotTouchProjectRules() {
		final WorklogRepository repository = mock(WorklogRepository.class);
		final ProjectAccessPolicy projects = mock(ProjectAccessPolicy.class);
		final ProjectMemberRepository members = mock(ProjectMemberRepository.class);
		final ProjectFeatureAssignmentRepository features = mock(ProjectFeatureAssignmentRepository.class);
		final EntityManager entityManager = mock(EntityManager.class);
		final WorklogService service = new WorklogService(repository, entityManager, projects, members, features, mock(ProjectActivityRecorder.class));
		when(entityManager.find(User.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(mock(User.class));
		when(repository.save(any(Worklog.class))).thenAnswer(invocation -> invocation.getArgument(0));

		service.upsert(7L, LocalDate.of(2026, 11, 23), "개인 노트", null);

		verifyNoInteractions(projects, members, features);
	}
}
