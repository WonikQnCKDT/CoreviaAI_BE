package org.wonik.coreviaai_be.domain.project.service.command;

import java.util.List;
import java.util.Set;

import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.service.result.TemplateDefaults.RequiredDeliverable;

/** 템플릿 신규 등록 입력(FR-PRJ-09, 관리자). 검증 규칙은 수정과 같은 것을 쓴다. */
public record CreateProjectTemplateCommand(
	String templateKey,
	String name,
	Methodology methodology,
	DepartmentType departmentType,
	List<String> phases,
	Set<ProjectActor> actors,
	Set<ProjectFeature> features,
	List<RequiredDeliverable> requiredDeliverables,
	List<ActionPermissionChangeCommand> defaultPermissions
) {

	/** 기본값 검증을 수정 경로와 공유하기 위한 변환. 버전은 신규 등록에서 쓰지 않는다. */
	public UpdateProjectTemplateCommand toValidationCommand() {
		return new UpdateProjectTemplateCommand(templateKey, 0L, name, methodology, departmentType, phases, actors,
			features, requiredDeliverables, defaultPermissions);
	}
}
