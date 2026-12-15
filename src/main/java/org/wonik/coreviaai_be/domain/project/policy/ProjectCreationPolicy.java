package org.wonik.coreviaai_be.domain.project.policy;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectTemplate;
import org.wonik.coreviaai_be.domain.project.service.command.CreateProjectCommand;
import org.wonik.coreviaai_be.domain.project.service.command.InitialMember;
import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 프로젝트 생성 규칙(FR-PRJ-01·06 인수 기준). 명령과 생성자 ID만으로 판정할 수 있는 규칙만 다루고,
 * DB를 봐야 하는 검증(코드 중복, 사용자·부서 상태)은 서비스가 한다.
 * FE가 비활성 항목을 회색으로 막더라도 서버에서 같은 규칙으로 다시 거부한다.
 * 템플릿은 화면 기본값일 뿐이라(FR-PRJ-09) 템플릿과 다른 운영 방식·액터·기능 조합도 허용한다.
 */
@Component
public class ProjectCreationPolicy {
	private final ProjectActionPolicy actionPolicy = new ProjectActionPolicy();

	/** @param creatorUserId 생성자. PM으로 자동 등록되므로 초대 멤버·게이트 승인자가 될 수 없다 */
	public void validate(final CreateProjectCommand command, final Long creatorUserId) {
		validate(command, creatorUserId, List.of());
	}

	/**
	 * @param templatePermissions 선택한 템플릿의 명시 권한. 요청 permissions에 없는 승인 액터의 산출물 승인 권한을 이 값으로 판정한다
	 */
	public void validate(
		final CreateProjectCommand command,
		final Long creatorUserId,
		final List<ActionPermissionChangeCommand> templatePermissions
	) {
		validatePeriod(command);
		validateDepartments(command);
		validateMethodology(command);
		validateTemplatePhases(command);
		validateActors(command);
		validateFeatures(command);
		validateMembers(command, creatorUserId);
		validatePermissions(command);
		validateGateApprover(command, templatePermissions);
	}

	/** 기간은 생성 후 입력할 수 있어 비어 있어도 된다. 둘 다 있을 때만 순서를 본다(시작일 = 종료일 허용). */
	private void validatePeriod(final CreateProjectCommand command) {
		if (command.startDate() != null && command.endDate() != null
			&& command.startDate().isAfter(command.endDate())) {
			throw new CustomException(ErrorCode.INVALID_PROJECT_PERIOD);
		}
	}

	/** 주관 부서는 0개·1개·여러 개 모두 허용하되 같은 부서를 두 번 지정할 수는 없다. */
	private void validateDepartments(final CreateProjectCommand command) {
		if (new HashSet<>(command.departmentIds()).size() != command.departmentIds().size()) {
			throw new CustomException(ErrorCode.DUPLICATE_PROJECT_DEPARTMENT);
		}
	}

	private void validateMethodology(final CreateProjectCommand command) {
		if (!command.methodology().isEnabled()) {
			throw new CustomException(ErrorCode.METHODOLOGY_NOT_AVAILABLE);
		}
	}

	/** PM은 필수 액터이고, 나머지는 선택한 부서 유형에서 선택 가능한 액터여야 한다. */
	/**
	 * 빈 템플릿(EMPTY)은 단계를 가질 수 없다(SCRUM-173). 요청에 단계를 넣으면 거부한다.
	 * 단계를 생략한 빈 템플릿 생성은 ProjectCreationService가 단계 없이 처리한다.
	 */
	private void validateTemplatePhases(final CreateProjectCommand command) {
		if (Long.valueOf(ProjectTemplate.EMPTY_ID).equals(command.templateId()) && !command.phases().isEmpty()) {
			throw new CustomException(ErrorCode.EMPTY_TEMPLATE_PHASES_NOT_ALLOWED);
		}
	}

	private void validateActors(final CreateProjectCommand command) {
		if (!command.departmentType().isEnabled()) {
			throw new CustomException(ErrorCode.DEPARTMENT_TYPE_NOT_AVAILABLE);
		}
		if (!command.actors().contains(ProjectActor.PM)) {
			throw new CustomException(ErrorCode.PM_ACTOR_REQUIRED);
		}
		for (final ProjectActor actor : command.actors()) {
			if (!actor.selectableFor(command.departmentType())) {
				throw new CustomException(ErrorCode.ACTOR_NOT_AVAILABLE);
			}
		}
	}

	/**
	 * 비활성 모듈(Git·캘린더)과 기능 의존성(산출물·게이트는 단계 필요)을 검증한다(FR-PRJ-06).
	 * 산출물·게이트 기능이 활성화되면 승인 권한이 있는 액터를 지정한다.
	 */
	private void validateFeatures(final CreateProjectCommand command) {
		final boolean hasPhases = !command.phases().isEmpty();
		ProjectFeaturePolicy.validate(command.features(), hasPhases);
	}

	/** 멤버 역할은 지정한 액터 중에서만 고르고, PM 역할은 생성자 자동 등록이라 초대로 줄 수 없다. */
	private void validateMembers(final CreateProjectCommand command, final Long creatorUserId) {
		final Set<Long> userIds = new HashSet<>();
		for (final InitialMember member : command.members()) {
			if (Objects.equals(member.userId(), creatorUserId)) {
				throw new CustomException(ErrorCode.CREATOR_ALREADY_PM);
			}
			ProjectMemberActors.requireNonEmpty(member.actors());
			member.actors().forEach(role -> ProjectMemberPolicy.requireInvitableRole(command.actors(), role));
			if (!userIds.add(member.userId())) {
				throw new CustomException(ErrorCode.DUPLICATE_PROJECT_MEMBER);
			}
		}
	}

	/** 게이트 승인 액터는 프로젝트에 지정되어야 하며 승인 권한이 있어야 한다. */
	private void validateGateApprover(
		final CreateProjectCommand command,
		final List<ActionPermissionChangeCommand> templatePermissions
	) {
		final ProjectActor approver = command.gateApproverActor();
		if (approver == null) {
			if (command.features().contains(ProjectFeature.DELIVERABLE)) {
				throw new CustomException(ErrorCode.GATE_APPROVER_REQUIRED);
			}
			return;
		}
		if (command.phases().isEmpty()) {
			throw new CustomException(ErrorCode.GATE_APPROVER_NOT_AVAILABLE);
		}
		if (!command.features().contains(ProjectFeature.DELIVERABLE)) {
			throw new CustomException(ErrorCode.DELIVERABLE_FEATURE_REQUIRED);
		}
		if (approver == ProjectActor.PM) {
			throw new CustomException(ErrorCode.GATE_APPROVER_CANNOT_BE_PM);
		}
		if (command.members().stream()
			.anyMatch(member -> member.actors().contains(ProjectActor.PM) && member.actors().contains(approver))) {
			throw new CustomException(ErrorCode.GATE_APPROVER_CANNOT_BE_PM);
		}
		final ProjectPermissionScope review = command.permissions().stream()
			.filter(change -> change.actor() == approver && change.action() == ProjectAction.DELIVERABLE_REVIEW)
			.map(ActionPermissionChangeCommand::scope).findFirst()
			.orElseGet(() -> ProjectActionDefaults.templateScopeOf(
				approver, ProjectAction.DELIVERABLE_REVIEW, templatePermissions));
		if (!command.actors().contains(approver) || review != ProjectPermissionScope.ALL) {
			throw new CustomException(ErrorCode.ACTOR_NOT_AVAILABLE);
		}
	}

	private void validatePermissions(final CreateProjectCommand command) {
		final Set<String> seen = new HashSet<>();
		for (final ActionPermissionChangeCommand change : command.permissions()) {
			if (!seen.add(change.actor() + ":" + change.action())) {
				throw new CustomException(ErrorCode.DUPLICATE_ACTION_PERMISSION);
			}
			if (!command.actors().contains(change.actor())) {
				throw new CustomException(ErrorCode.ACTOR_NOT_AVAILABLE);
			}
			actionPolicy.validateChange(change.action(), change.actor(), change.scope(), command.features());
		}
	}
}
