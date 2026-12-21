package org.wonik.coreviaai_be.domain.project.entity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;

/** SCRUM-133: 프로젝트 완료·다시 진행 상태 전환. */
class ProjectStatusTransitionTest {

	@Test
	@DisplayName("계획 상태 프로젝트를 완료하면 COMPLETED가 되고, 다시 완료해도 바뀌지 않는다")
	void completeOnce() {
		final Project project = newProject();

		assertThat(project.complete()).isTrue();
		assertThat(project.getStatus()).isEqualTo(ProjectStatus.COMPLETED);
		assertThat(project.complete()).isFalse();
		assertThat(project.getStatus()).isEqualTo(ProjectStatus.COMPLETED);
	}

	@Test
	@DisplayName("완료한 프로젝트를 다시 진행하면 IN_PROGRESS가 되고, 다시 요청해도 바뀌지 않는다")
	void reopenCompleted() {
		final Project project = newProject();
		project.complete();

		assertThat(project.reopen()).isTrue();
		assertThat(project.getStatus()).isEqualTo(ProjectStatus.IN_PROGRESS);
		assertThat(project.reopen()).isFalse();
		assertThat(project.getStatus()).isEqualTo(ProjectStatus.IN_PROGRESS);
	}

	@Test
	@DisplayName("완료가 아닌 프로젝트의 다시 진행은 상태를 바꾸지 않는다")
	void reopenNotCompleted() {
		final Project project = newProject();

		assertThat(project.reopen()).isFalse();
		assertThat(project.getStatus()).isEqualTo(ProjectStatus.PLANNED);
	}

	private static Project newProject() {
		return Project.create("CODE-1", "프로젝트", null, null, ProjectVisibility.COMPANY, null,
			Methodology.NONE, DepartmentType.SW, 1L);
	}
}
