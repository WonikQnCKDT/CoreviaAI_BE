package org.wonik.coreviaai_be.domain.project.dto.response;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.service.result.ActionPermissionResult;

/** 행위 권한 한 칸. feature가 null이면 기능과 무관한 프로젝트 공통 행위다. 화면은 pmRequired·pmOnly로 잠금 표시를 한다. */
public record ActionPermissionResponse(
	ProjectActor actor,
	ProjectAction action,
	ProjectFeature feature,
	boolean pmRequired,
	boolean pmOnly,
	ProjectPermissionScope scope
) {

	public static ActionPermissionResponse from(final ActionPermissionResult result) {
		return new ActionPermissionResponse(
			result.actor(),
			result.action(),
			result.action().getFeature(),
			result.action().isPmRequired(),
			result.action().isPmOnly(),
			result.scope()
		);
	}
}
