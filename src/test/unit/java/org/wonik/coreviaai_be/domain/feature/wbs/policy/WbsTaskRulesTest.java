package org.wonik.coreviaai_be.domain.feature.wbs.policy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

/**
 * 직접 등록·수정하는 WBS 항목의 기간·담당자 규칙. 프로젝트 기간 2026-12-01 ~ 2027-03-31(기간 없음은 별도).
 */
class WbsTaskRulesTest {

	private static final long PROJECT_ID = 1L;

	private final ProjectMemberRepository memberRepository = mock(ProjectMemberRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final WbsTaskRules rules = new WbsTaskRules(memberRepository, userRepository);

	@Test
	@DisplayName("기간 경계: 프로젝트 첫날·마지막날, 하루짜리 작업은 통과")
	void scheduleBoundaries() {
		final Project project = project(date("2026-12-01"), date("2027-03-31"));

		assertThatCode(() -> {
			rules.validateSchedule(project, date("2026-12-01"), date("2027-03-31"));
			rules.validateSchedule(project, date("2026-12-31"), date("2026-12-31"));
		}).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("기간 위반: 시작일 > 종료일(하루 차이), 프로젝트 시작 전날 시작, 프로젝트 종료 다음날 종료는 INVALID_WBS_SCHEDULE")
	void scheduleViolations() {
		final Project project = project(date("2026-12-01"), date("2027-03-31"));

		expectError(() -> rules.validateSchedule(project, date("2026-12-11"), date("2026-12-10")));
		expectError(() -> rules.validateSchedule(project, date("2026-11-30"), date("2026-12-10")));
		expectError(() -> rules.validateSchedule(project, date("2027-03-01"), date("2027-04-01")));
	}

	@Test
	@DisplayName("프로젝트 기간이 없거나 한쪽만 있으면 있는 쪽만 확인한다")
	void projectWithoutPeriod() {
		assertThatCode(() -> rules.validateSchedule(project(null, null), date("2000-01-01"), date("2099-12-31")))
			.doesNotThrowAnyException();
		assertThatCode(() -> rules.validateSchedule(project(date("2026-12-01"), null), date("2026-12-01"), date("2099-12-31")))
			.doesNotThrowAnyException();
		expectError(() -> rules.validateSchedule(project(null, date("2027-03-31")), date("2027-01-01"), date("2027-04-01")));
	}

	@Test
	@SuppressWarnings("unchecked")
	@DisplayName("담당자: 미지정 통과, 활성 멤버 통과, 비멤버·비활성 멤버·없는 사용자는 INVALID_TASK_ASSIGNEE")
	void assignee() {
		when(memberRepository.findAllByProjectIdAndUserIdIn(eq(PROJECT_ID), anyCollection()))
			.thenAnswer(invocation -> ((Collection<Long>)invocation.getArgument(1)).stream()
				.filter(id -> id != 12L).map(id -> ProjectMember.of(PROJECT_ID, id, ProjectActor.DEVELOPER)).toList());
		when(userRepository.findAllById(anyCollection())).thenAnswer(invocation -> ((Collection<Long>)invocation.getArgument(0))
			.stream().filter(id -> id != 13L).map(id -> user(id, id != 11L)).toList());

		assertThatCode(() -> {
			rules.validateAssignee(PROJECT_ID, null);
			rules.validateAssignee(PROJECT_ID, java.util.Set.of(10L));
		}).doesNotThrowAnyException();
		expectAssigneeError(11L);
		expectAssigneeError(12L);
		expectAssigneeError(13L);
	}

	private void expectAssigneeError(final Long userId) {
		assertThatThrownBy(() -> rules.validateAssignee(PROJECT_ID, java.util.Set.of(userId)))
			.isInstanceOf(CustomException.class)
			.extracting(error -> ((CustomException)error).getErrorCode())
			.isEqualTo(ErrorCode.INVALID_TASK_ASSIGNEE);
	}

	private static void expectError(final Runnable call) {
		assertThatThrownBy(call::run)
			.isInstanceOf(CustomException.class)
			.extracting(error -> ((CustomException)error).getErrorCode())
			.isEqualTo(ErrorCode.INVALID_WBS_SCHEDULE);
	}

	private static Project project(final LocalDate start, final LocalDate end) {
		final Project project = mock(Project.class);
		when(project.getStartDate()).thenReturn(start);
		when(project.getEndDate()).thenReturn(end);
		return project;
	}

	private static User user(final Long id, final boolean active) {
		final User user = mock(User.class);
		when(user.getId()).thenReturn(id);
		when(user.isActive()).thenReturn(active);
		return user;
	}

	private static LocalDate date(final String value) {
		return LocalDate.parse(value);
	}
}
