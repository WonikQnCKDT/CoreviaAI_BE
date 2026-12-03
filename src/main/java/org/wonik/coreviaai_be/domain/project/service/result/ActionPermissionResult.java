package org.wonik.coreviaai_be.domain.project.service.result;

import org.wonik.coreviaai_be.domain.project.entity.ProjectActionPermission;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;

public record ActionPermissionResult(
	ProjectActor actor,
	ProjectAction action,
	ProjectPermissionScope scope
) {

	public static ActionPermissionResult from(final ProjectActionPermission permission) {
		return new ActionPermissionResult(permission.getActor(), permission.getAction(), permission.getScope());
	}
}
