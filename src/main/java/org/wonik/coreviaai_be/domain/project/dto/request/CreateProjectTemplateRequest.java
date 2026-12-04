package org.wonik.coreviaai_be.domain.project.dto.request;

import java.util.List;
import java.util.Set;

import org.wonik.coreviaai_be.domain.project.dto.request.UpdateActionPermissionsRequest.ActionPermissionChangeRequest;
import org.wonik.coreviaai_be.domain.project.dto.request.UpdateProjectTemplateRequest.RequiredDeliverableRequest;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.service.command.CreateProjectTemplateCommand;
import org.wonik.coreviaai_be.domain.project.service.result.TemplateDefaults.RequiredDeliverable;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 템플릿 신규 등록(FR-PRJ-09). 시스템 관리자만 호출한다. 키는 영문 대문자로 시작하는 2~20자이며,
 * 프로젝트 테이블의 template 컬럼(VARCHAR(20))에 그대로 들어가므로 20자를 넘을 수 없다.
 * defaultPermissions를 생략하면 공통 기본 권한을 그대로 쓴다.
 */
public record CreateProjectTemplateRequest(
	@NotBlank(message = "템플릿 키를 입력해 주세요")
	@Pattern(regexp = "^[A-Z][A-Z0-9_]{1,19}$", message = "템플릿 키는 영문 대문자로 시작하는 영문 대문자·숫자·밑줄 2~20자로 입력해 주세요")
	String templateKey,

	@NotBlank(message = "템플릿 이름을 입력해 주세요")
	@Size(max = 100, message = "템플릿 이름은 100자 이하로 입력해 주세요")
	String name,

	@NotNull(message = "운영 방식을 선택해 주세요")
	Methodology methodology,

	DepartmentType departmentType,

	@NotNull(message = "기본 단계를 확인해 주세요")
	@Size(max = CreateProjectRequest.MAX_PHASES, message = "프로젝트 단계는 최대 20개까지 지정할 수 있습니다")
	List<@NotBlank(message = "단계 이름을 입력해 주세요") @Size(max = CreateProjectRequest.MAX_PHASE_NAME_LENGTH,
		message = "단계 이름은 100자 이하로 입력해 주세요") String> phases,

	@NotEmpty(message = "액터를 지정해 주세요")
	Set<@NotNull(message = "액터 값을 확인해 주세요") ProjectActor> actors,

	@NotNull(message = "기능 구성을 선택해 주세요")
	Set<@NotNull(message = "기능 모듈 값을 확인해 주세요") ProjectFeature> features,

	@NotNull(message = "필수 산출물을 확인해 주세요")
	@Size(max = 100, message = "필수 산출물은 최대 100개까지 지정할 수 있습니다")
	List<@NotNull(message = "필수 산출물 값을 확인해 주세요") @Valid RequiredDeliverableRequest> requiredDeliverables,

	@Size(max = 90, message = "기본 권한 설정은 최대 90개까지 지정할 수 있습니다")
	List<@NotNull(message = "권한 값을 확인해 주세요") @Valid ActionPermissionChangeRequest> defaultPermissions
) {

	public CreateProjectTemplateCommand toCommand() {
		return new CreateProjectTemplateCommand(
			templateKey,
			name,
			methodology,
			departmentType,
			List.copyOf(phases),
			Set.copyOf(actors),
			Set.copyOf(features),
			requiredDeliverables.stream()
				.map(item -> new RequiredDeliverable(item.phaseName(), item.name()))
				.toList(),
			defaultPermissions == null ? List.of()
				: defaultPermissions.stream().map(ActionPermissionChangeRequest::toCommand).toList()
		);
	}
}
