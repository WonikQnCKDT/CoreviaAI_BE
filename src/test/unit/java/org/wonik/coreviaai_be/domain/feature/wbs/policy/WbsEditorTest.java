package org.wonik.coreviaai_be.domain.feature.wbs.policy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 3.2 복수 액터 합집합 + 3.3 권한 매트릭스 WBS-01의 업무 규칙. 사용자 10이 판정 대상,
 * 작업 담당자는 10(본인) 또는 20(다른 사람). scope는 게이트가 액터 합집합으로 구한 값이다.
 */
class WbsEditorTest {

	private static final long ME = 10L;
	private static final long OTHER = 20L;

	@Test
	@DisplayName("PM: 범위와 관계없이 하위작업 추가·수정·배정·PM 전용 작업 모두 허용")
	void pmCanDoEverything() {
		final WbsEditor pm = editor(Set.of(ProjectActor.PM), ProjectPermissionScope.ALL);

		assertThatCode(() -> {
			pm.requirePm();
			pm.requireCanAddSubtaskUnder(taskAssignedTo(OTHER));
			pm.requireCanUpdate(taskAssignedTo(null));
			pm.requireCanAssignOnCreate(java.util.Set.of(OTHER));
		}).doesNotThrowAnyException();
	}

	@ParameterizedTest
	@EnumSource(value = ProjectActor.class, names = {"DEVELOPER", "QA"})
	@DisplayName("개발자·QA(범위 OWN): 본인 담당 작업만 수정·하위작업 추가, 담당자는 비우거나 본인만, PM 전용 작업은 403")
	void developerAndQaWithOwnScope(final ProjectActor actor) {
		final WbsEditor editor = editor(Set.of(actor), ProjectPermissionScope.OWN);

		assertThatCode(() -> {
			editor.requireCanAddSubtaskUnder(taskAssignedTo(ME));
			editor.requireCanUpdate(taskAssignedTo(ME));
			editor.requireCanAssignOnCreate(null);
			editor.requireCanAssignOnCreate(java.util.Set.of(ME));
		}).doesNotThrowAnyException();

		expectError(() -> editor.requireCanUpdate(taskAssignedTo(OTHER)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		expectError(() -> editor.requireCanUpdate(taskAssignedTo(null)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		expectError(() -> editor.requireCanAddSubtaskUnder(taskAssignedTo(OTHER)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		expectError(() -> editor.requireCanAssignOnCreate(java.util.Set.of(OTHER)), ErrorCode.PROJECT_PM_ONLY);
		expectError(editor::requirePm, ErrorCode.PROJECT_PM_ONLY);
	}

	@Test
	@DisplayName("현업 담당자 + QA(합집합 OWN): 대표 액터와 무관하게 본인 담당 작업을 수정할 수 있다")
	void multiActorUsesUnionScopeNotPrimaryActor() {
		final WbsEditor editor = editor(Set.of(ProjectActor.BUSINESS_OWNER, ProjectActor.QA), ProjectPermissionScope.OWN);

		assertThatCode(() -> {
			editor.requireCanUpdate(taskAssignedTo(ME));
			editor.requireCanAddSubtaskUnder(taskAssignedTo(ME));
		}).doesNotThrowAnyException();

		expectError(() -> editor.requireCanUpdate(taskAssignedTo(OTHER)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
	}

	@Test
	@DisplayName("매트릭스에서 현업 담당자 범위를 ALL로 바꾸면 담당이 아닌 작업도 수정할 수 있다(설정값 반영)")
	void configuredAllScopeOverridesAssigneeCheck() {
		final WbsEditor editor = editor(Set.of(ProjectActor.BUSINESS_OWNER), ProjectPermissionScope.ALL);

		assertThatCode(() -> editor.requireCanUpdate(taskAssignedTo(OTHER))).doesNotThrowAnyException();
		expectError(() -> editor.requireCanAssignOnCreate(java.util.Set.of(OTHER)), ErrorCode.PROJECT_PM_ONLY);
	}

	@Test
	@DisplayName("현업 담당자(범위 NONE 이 판정까지 온 경우): 담당 작업이어도 수정·하위작업 추가 403")
	void businessOwnerWithoutScopeIsReadOnly() {
		final WbsEditor owner = editor(Set.of(ProjectActor.BUSINESS_OWNER), ProjectPermissionScope.NONE);

		expectError(() -> owner.requireCanUpdate(taskAssignedTo(ME)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		expectError(() -> owner.requireCanAddSubtaskUnder(taskAssignedTo(ME)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		expectError(owner::requirePm, ErrorCode.PROJECT_PM_ONLY);
	}

	@Test
	@DisplayName("멤버가 아닌 열람자·경영진(액터 없음, 범위 NONE): 모든 변경 403")
	void nonMemberReadOnly() {
		final WbsEditor viewer = editor(Set.of(), ProjectPermissionScope.NONE);

		expectError(() -> viewer.requireCanUpdate(taskAssignedTo(ME)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		expectError(() -> viewer.requireCanAddSubtaskUnder(taskAssignedTo(ME)), ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		expectError(viewer::requirePm, ErrorCode.PROJECT_PM_ONLY);
	}

	private static WbsEditor editor(final Set<ProjectActor> actors, final ProjectPermissionScope scope) {
		return new WbsEditor(null, ME, actors, scope);
	}

	private static WbsTask taskAssignedTo(final Long assigneeUserId) {
		return WbsTask.task(1L, 1, new TaskDetails("작업", null, assigneeUserId, LocalDate.of(2026, 12, 1),
			LocalDate.of(2026, 12, 5), null), WbsItemSource.MANUAL, 1L);
	}

	private static void expectError(final Runnable call, final ErrorCode errorCode) {
		assertThatThrownBy(call::run)
			.isInstanceOf(CustomException.class)
			.extracting(error -> ((CustomException)error).getErrorCode())
			.isEqualTo(errorCode);
	}
}
