package org.wonik.coreviaai_be.domain.project.dto.response;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;

/** 템플릿에 명시한 액터·행위 권한 한 칸(FR-PRJ-09). */
public record TemplatePermissionResponse(
	ProjectActor actor,
	ProjectAction action,
	ProjectPermissionScope scope
) {

	public static TemplatePermissionResponse from(final ActionPermissionChangeCommand permission) {
		return new TemplatePermissionResponse(permission.actor(), permission.action(), permission.scope());
	}
}
