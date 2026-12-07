package org.wonik.coreviaai_be.domain.project.service.command;

import java.util.List;
import java.util.Set;

import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.service.result.TemplateDefaults.RequiredDeliverable;

/**
 * 템플릿 수정 입력. defaultPermissions가 null이면 기존 권한을 유지하고, 목록을 주면 명시 설정 전체를 바꾼다(빈 목록은 명시 설정을 비운다).
 */
public record UpdateProjectTemplateCommand(
	String templateKey,
	long version,
	String name,
	Methodology methodology,
	DepartmentType departmentType,
	List<String> phases,
	Set<ProjectActor> actors,
	Set<ProjectFeature> features,
	List<RequiredDeliverable> requiredDeliverables,
	List<ActionPermissionChangeCommand> defaultPermissions
) {
}
