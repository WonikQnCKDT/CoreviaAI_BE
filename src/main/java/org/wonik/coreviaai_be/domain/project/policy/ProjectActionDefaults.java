package org.wonik.coreviaai_be.domain.project.policy;

import java.util.List;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;

import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.ALL;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.NONE;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.OWN;

/**
 * 기본 IT(폭포수) 템플릿의 행위 권한(요구사항 명세서 3.3, FR-PRJ-09). 프로젝트 생성 시 이 값을 복사하고 이후에는 PM이 바꾼다.
 * 여기 값과 V39 마이그레이션의 기존 프로젝트 백필 값은 같아야 한다.
 * 제조 부서 액터는 MVP에서 비활성이라 모든 행위가 NONE이다(FR-PRJ-01 액터 지정).
 */
public final class ProjectActionDefaults {

	private ProjectActionDefaults() {
	}

	public static ProjectPermissionScope scopeOf(final ProjectActor actor, final ProjectAction action) {
		if (action.isPmOnly()) {
			return actor == ProjectActor.PM ? ALL : NONE;
		}
		if (actor == ProjectActor.PM) {
			// PM은 게이트 승인 권한을 갖지 않는다(자기 승인 금지, 3.2).
			return action == ProjectAction.DELIVERABLE_REVIEW ? NONE : ALL;
		}
		if (!isSoftwareActor(actor)) {
			return NONE;
		}
		return softwareScopeOf(actor, action);
	}

	/**
	 * 템플릿이 명시한 칸이 있으면 그 값을, 없으면 공통 기본값을 돌려준다(SCRUM-188).
	 * 프로젝트 생성 행과 승인 액터 검사가 같은 값을 보도록 이 함수로만 조회한다.
	 */
	public static ProjectPermissionScope templateScopeOf(
		final ProjectActor actor,
		final ProjectAction action,
		final List<ActionPermissionChangeCommand> templatePermissions
	) {
		for (final ActionPermissionChangeCommand permission : templatePermissions) {
			if (permission.actor() == actor && permission.action() == action) {
				return permission.scope();
			}
		}
		return scopeOf(actor, action);
	}

	private static boolean isSoftwareActor(final ProjectActor actor) {
		return actor == ProjectActor.BUSINESS_OWNER || actor == ProjectActor.DEVELOPER || actor == ProjectActor.QA;
	}

	/** 현업 담당자·개발자·QA 순서로 정한 값(3.3 행 기준). */
	private static ProjectPermissionScope softwareScopeOf(final ProjectActor actor, final ProjectAction action) {
		return switch (action) {
			case WBS_EDIT, TASK_EDIT, CALENDAR_EDIT, KANBAN_MOVE, DELIVERABLE_SUBMIT -> pick(actor, NONE, OWN, OWN);
			case MILESTONE_EDIT -> NONE;
			case COMMENT_WRITE, FILE_UPLOAD -> ALL;
			case MEETING_EDIT, BOARD_POST, ISSUE_EDIT, NOTE_EDIT -> OWN;
			case DELIVERABLE_REVIEW -> pick(actor, ALL, NONE, ALL);
			case ISSUE_WORKFLOW -> pick(actor, NONE, OWN, ALL);
			default -> NONE;
		};
	}

	private static ProjectPermissionScope pick(
		final ProjectActor actor,
		final ProjectPermissionScope businessOwner,
		final ProjectPermissionScope developer,
		final ProjectPermissionScope qa
	) {
		return switch (actor) {
			case BUSINESS_OWNER -> businessOwner;
			case DEVELOPER -> developer;
			default -> qa;
		};
	}
}
