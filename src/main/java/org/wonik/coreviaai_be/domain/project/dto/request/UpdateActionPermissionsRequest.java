package org.wonik.coreviaai_be.domain.project.dto.request;

import java.util.List;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record UpdateActionPermissionsRequest(
	@NotEmpty @Valid List<ActionPermissionChangeRequest> changes
) {

	public List<ActionPermissionChangeCommand> toCommands() {
		return changes.stream().map(ActionPermissionChangeRequest::toCommand).toList();
	}

	public record ActionPermissionChangeRequest(
		@NotNull ProjectActor actor,
		@NotNull ProjectAction action,
		@NotNull ProjectPermissionScope scope
	) {

		ActionPermissionChangeCommand toCommand() {
			return new ActionPermissionChangeCommand(actor, action, scope);
		}
	}
}
