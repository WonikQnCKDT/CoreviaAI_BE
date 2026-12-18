package org.wonik.coreviaai_be.domain.management.worklog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.service.ProjectActivityRecorder;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsTaskAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskDetailService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskHistoryRecorder;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogTaskRepository;
import org.wonik.coreviaai_be.domain.management.worklog.service.result.ProjectNoteWorklogResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.persistence.EntityManager;

/** FR-PSN-03: 프로젝트 노트 업무일지 원문은 PM만, 노트 기능이 켜진 프로젝트에서만 조회한다. */
class WorklogTaskServiceTest {

	private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
	private static final LocalDate TO = LocalDate.of(2026, 12, 5);

	private final WorklogRepository logs = mock(WorklogRepository.class);
	private final ProjectAccessPolicy projects = mock(ProjectAccessPolicy.class);
	private final ProjectFeatureAssignmentRepository features = mock(ProjectFeatureAssignmentRepository.class);

	private WorklogTaskService service() {
		return new WorklogTaskService(mock(WorklogTaskRepository.class), logs, mock(WbsTaskRepository.class),
			mock(WbsTaskAccessPolicy.class), projects, mock(TaskDetailService.class), mock(TaskHistoryRecorder.class), features,
			mock(EntityManager.class), mock(ProjectActivityRecorder.class));
	}

	@Test
	void nonPmCannotReadProjectNotesAndNothingIsQueried() {
		when(projects.getManagedProject(5L, 9L)).thenThrow(new CustomException(ErrorCode.PROJECT_PM_ONLY));

		final CustomException error = catchThrowableOfType(CustomException.class,
			() -> service().findProjectNotes(5L, 9L, FROM, TO));

		assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PROJECT_PM_ONLY);
		verifyNoInteractions(logs);
	}

	@Test
	void disabledNoteFeatureBlocksPmReadEvenForPm() {
		when(projects.getManagedProject(5L, 9L)).thenReturn(mock(Project.class));
		when(features.existsByProjectIdAndFeature(9L, ProjectFeature.NOTE)).thenReturn(false);

		final CustomException error = catchThrowableOfType(CustomException.class,
			() -> service().findProjectNotes(5L, 9L, FROM, TO));

		assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FEATURE_DISABLED);
		verifyNoInteractions(logs);
	}

	@Test
	void pmReadsOnlyProjectNoteRowsForTheRequestedRange() {
		when(projects.getManagedProject(5L, 9L)).thenReturn(mock(Project.class));
		when(features.existsByProjectIdAndFeature(9L, ProjectFeature.NOTE)).thenReturn(true);
		when(logs.findProjectNotes(9L, FROM, TO))
			.thenReturn(List.of(Worklog.create(7L, FROM, "프로젝트 원문", 9L)));

		final List<ProjectNoteWorklogResult> result = service().findProjectNotes(5L, 9L, FROM, TO);

		assertThat(result).singleElement().satisfies(row -> {
			assertThat(row.userId()).isEqualTo(7L);
			assertThat(row.logDate()).isEqualTo(FROM);
			assertThat(row.content()).isEqualTo("프로젝트 원문");
		});
		verify(logs).findProjectNotes(9L, FROM, TO);
	}

	@Test
	void reversedRangeIsRejectedBeforeQuerying() {
		when(projects.getManagedProject(5L, 9L)).thenReturn(mock(Project.class));
		when(features.existsByProjectIdAndFeature(9L, ProjectFeature.NOTE)).thenReturn(true);

		catchThrowableOfType(CustomException.class, () -> service().findProjectNotes(5L, 9L, TO, FROM));

		verifyNoInteractions(logs);
	}
}
