package org.wonik.coreviaai_be.domain.project.service.command;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;

/** 행위 권한 한 칸을 새 범위로 바꾸는 요청(FR-PRJ-15). */
public record ActionPermissionChangeCommand(
	ProjectActor actor,
	ProjectAction action,
	ProjectPermissionScope scope
) {
}
