package org.wonik.coreviaai_be.domain.feature.wbs.policy;

import java.util.Set;
import java.util.Collection;

import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * WBS를 바꾸려는 사용자의 업무 규칙(3.2 복수 액터 합집합, 3.3 권한 매트릭스 WBS-01).
 * <ul>
 *   <li>PM 액터가 있으면 작업·하위작업 생성·수정·삭제·이동, 담당자 배정 모두(PM 전용 규칙)</li>
 *   <li>그 밖에는 행위 범위(ProjectActionGate가 액터 합집합으로 구한 값)로 판정한다.
 *       ALL이면 모든 작업, OWN이면 본인이 담당한 작업만. 역할 이름은 보지 않는다</li>
 * </ul>
 * 담당자 배정·이동·삭제 같은 PM 전용 행위는 scope와 무관하게 PM만 한다.
 * 역할 판정은 enum으로 한다(역할 이름 문자열 비교 금지, 보안 지침).
 *
 * @param project 잠근 프로젝트 행
 * @param userId  요청 사용자
 * @param actors  요청 사용자가 가진 프로젝트 액터 집합. 멤버가 아니면 빈 집합
 * @param scope   이 행위에 대한 액터 합집합 범위(NONE이면 게이트에서 이미 거부된 상태)
 */
public record WbsEditor(Project project, Long userId, Set<ProjectActor> actors, ProjectPermissionScope scope) {

	public boolean isPm() {
		return actors.contains(ProjectActor.PM);
	}

	public void requirePm() {
		if (!isPm()) {
			throw new CustomException(ErrorCode.PROJECT_PM_ONLY);
		}
	}

	/** 하위작업 추가: PM이거나, 상위 작업에 대해 범위가 ALL이거나 담당 작업이 OWN인 경우. */
	public void requireCanAddSubtaskUnder(final WbsTask parent) {
		requireScopeFor(parent);
	}

	/** 기본 필드 수정: PM이거나, 범위가 ALL이거나 담당 작업이 OWN인 경우. */
	public void requireCanUpdate(final WbsTask task) {
		requireScopeFor(task);
	}

	/**
	 * 담당자 지정은 업무 배정이라 PM만 한다(3.2 PM 권한 '업무 배정'). 범위가 ALL·OWN인 사용자가 하위작업을 만들 때는
	 * 담당자를 비우거나 본인으로만 지정할 수 있다.
	 */
	public void requireCanAssignOnCreate(final Collection<Long> assigneeUserIds) {
		if (!isPm() && assigneeUserIds != null
			&& assigneeUserIds.stream().anyMatch(assigneeUserId -> !assigneeUserId.equals(userId))) {
			throw new CustomException(ErrorCode.PROJECT_PM_ONLY);
		}
	}

	private void requireScopeFor(final WbsTask task) {
		if (isPm() || scope == ProjectPermissionScope.ALL) {
			return;
		}
		if (scope != ProjectPermissionScope.OWN || !task.isAssignedTo(userId)) {
			throw new CustomException(ErrorCode.WBS_TASK_ASSIGNEE_ONLY);
		}
	}
}
