package org.wonik.coreviaai_be.domain.project.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.dto.response.ProjectTemplateResponse;
import org.wonik.coreviaai_be.domain.project.entity.ProjectTemplateDefinition;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionDefaults;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectTemplateRepository;
import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;
import org.wonik.coreviaai_be.domain.project.service.command.CreateProjectTemplateCommand;
import org.wonik.coreviaai_be.domain.project.service.command.UpdateProjectTemplateCommand;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

/** 템플릿별 기본 액터·행위 권한(SCRUM-188, FR-PRJ-09·FR-PRJ-15). 저장·검증·생성 기본값 조회를 확인한다. */
class ProjectTemplatePermissionTest {

	private static final String KEY = "CUSTOM_DEV";
	private static final Set<ProjectActor> ACTORS = Set.of(ProjectActor.PM, ProjectActor.DEVELOPER,
		ProjectActor.BUSINESS_OWNER, ProjectActor.QA);
	private static final Set<ProjectFeature> FEATURES = Set.of(ProjectFeature.WBS, ProjectFeature.DELIVERABLE,
		ProjectFeature.ISSUE);

	private final ProjectTemplateRepository repository = mock(ProjectTemplateRepository.class);
	private final ProjectTemplateService service = new ProjectTemplateService(repository, mock(AuditLogger.class),
		new JsonMapper(), new ProjectActionPolicy());

	@Test
	void templateValueWinsOverCommonDefaultOnlyForListedCell() {
		final List<ActionPermissionChangeCommand> template = List.of(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.WBS_EDIT, ProjectPermissionScope.ALL));

		assertThat(ProjectActionDefaults.templateScopeOf(ProjectActor.DEVELOPER, ProjectAction.WBS_EDIT, template))
			.isEqualTo(ProjectPermissionScope.ALL);
		assertThat(ProjectActionDefaults.templateScopeOf(ProjectActor.DEVELOPER, ProjectAction.KANBAN_MOVE, template))
			.isEqualTo(ProjectActionDefaults.scopeOf(ProjectActor.DEVELOPER, ProjectAction.KANBAN_MOVE));
	}

	@Test
	void savesPerActorPermissionsAndReturnsThemForCreation() {
		final ProjectTemplateDefinition saved = saveTemplate(List.of(
			new ActionPermissionChangeCommand(ProjectActor.QA, ProjectAction.ISSUE_WORKFLOW, ProjectPermissionScope.OWN),
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.DELIVERABLE_REVIEW,
				ProjectPermissionScope.ALL)));
		when(repository.findByTemplateKey(KEY)).thenReturn(Optional.of(saved));

		assertThat(service.defaultPermissions(KEY)).containsExactly(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.DELIVERABLE_REVIEW,
				ProjectPermissionScope.ALL),
			new ActionPermissionChangeCommand(ProjectActor.QA, ProjectAction.ISSUE_WORKFLOW, ProjectPermissionScope.OWN));
	}

	@Test
	void legacyConfigWithoutPermissionsMeansCommonDefaults() {
		final ProjectTemplateDefinition legacy = ProjectTemplateDefinition.create(KEY, "기존", Methodology.NONE,
			DepartmentType.SW, "{\"phases\":[],\"actors\":[\"PM\"],\"features\":[],\"requiredDeliverables\":[]}", "ACTIVE");
		when(repository.findByTemplateKey(KEY)).thenReturn(Optional.of(legacy));

		assertThat(service.defaultPermissions(KEY)).isEmpty();
	}

	@Test
	void rejectsDuplicateCellAndActorOutsideTemplate() {
		assertCreateRejects(List.of(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.WBS_EDIT, ProjectPermissionScope.OWN),
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.WBS_EDIT, ProjectPermissionScope.ALL)),
			ErrorCode.DUPLICATE_ACTION_PERMISSION);
		assertCreateRejects(List.of(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.WBS_EDIT, ProjectPermissionScope.OWN)),
			ErrorCode.ACTOR_NOT_AVAILABLE, Set.of(ProjectActor.PM, ProjectActor.QA));
	}

	@Test
	void keepsPmRequiredAndPmOnlyRulesForTemplates() {
		// PM 필수 권한(PERMISSION_MANAGE)은 PM에게 ALL로 고정된다.
		assertCreateRejects(List.of(
			new ActionPermissionChangeCommand(ProjectActor.PM, ProjectAction.PERMISSION_MANAGE, ProjectPermissionScope.NONE)),
			ErrorCode.PM_REQUIRED_PERMISSION_LOCKED);
		// PM 전용 행위는 다른 액터에게 줄 수 없다.
		assertCreateRejects(List.of(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.MEMBER_MANAGE, ProjectPermissionScope.ALL)),
			ErrorCode.PM_ONLY_PERMISSION);
		// PM은 산출물 승인 권한을 가질 수 없다(자기 승인 금지).
		assertCreateRejects(List.of(
			new ActionPermissionChangeCommand(ProjectActor.PM, ProjectAction.DELIVERABLE_REVIEW, ProjectPermissionScope.ALL)),
			ErrorCode.PM_CANNOT_REVIEW_DELIVERABLE);
	}

	@Test
	void rejectsCellOfFeatureTheTemplateDoesNotEnable() {
		assertCreateRejects(List.of(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.BOARD_POST, ProjectPermissionScope.ALL)),
			ErrorCode.ACTION_FEATURE_DISABLED, ACTORS, Set.of(ProjectFeature.WBS));
	}

	@Test
	void updateWithoutPermissionsKeepsExistingAndEmptyListResetsToCommonDefaults() {
		final ProjectTemplateDefinition saved = saveTemplate(List.of(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.WBS_EDIT, ProjectPermissionScope.ALL)));
		when(repository.findByTemplateKeyForUpdate(KEY)).thenReturn(Optional.of(saved));

		final ProjectTemplateResponse kept = service.update(null, updateCommand(null));
		assertThat(kept.defaultPermissions()).hasSize(1);

		final ProjectTemplateResponse reset = service.update(null, updateCommand(List.of()));
		assertThat(reset.defaultPermissions()).isEmpty();
	}

	@Test
	void updateReplacesWholeExplicitSetWhenListGiven() {
		final ProjectTemplateDefinition saved = saveTemplate(List.of(
			new ActionPermissionChangeCommand(ProjectActor.DEVELOPER, ProjectAction.WBS_EDIT, ProjectPermissionScope.ALL)));
		when(repository.findByTemplateKeyForUpdate(KEY)).thenReturn(Optional.of(saved));

		final ProjectTemplateResponse updated = service.update(null, updateCommand(List.of(
			new ActionPermissionChangeCommand(ProjectActor.QA, ProjectAction.TASK_EDIT, ProjectPermissionScope.OWN))));

		assertThat(updated.defaultPermissions()).extracting(p -> p.actor() + ":" + p.action() + ":" + p.scope())
			.containsExactly("QA:TASK_EDIT:OWN");
	}

	private ProjectTemplateDefinition saveTemplate(final List<ActionPermissionChangeCommand> permissions) {
		final ProjectTemplateDefinition[] holder = new ProjectTemplateDefinition[1];
		when(repository.findByTemplateKey(KEY)).thenReturn(Optional.empty());
		when(repository.save(any())).thenAnswer(invocation -> {
			holder[0] = invocation.getArgument(0);
			return holder[0];
		});
		service.create(null, new CreateProjectTemplateCommand(KEY, "개발 프로젝트", Methodology.WATERFALL, DepartmentType.SW,
			List.of("분석"), ACTORS, FEATURES, List.of(), permissions));
		return holder[0];
	}

	private void assertCreateRejects(final List<ActionPermissionChangeCommand> permissions, final ErrorCode code) {
		assertCreateRejects(permissions, code, ACTORS, FEATURES);
	}

	private void assertCreateRejects(
		final List<ActionPermissionChangeCommand> permissions,
		final ErrorCode code,
		final Set<ProjectActor> actors
	) {
		assertCreateRejects(permissions, code, actors, FEATURES);
	}

	private void assertCreateRejects(
		final List<ActionPermissionChangeCommand> permissions,
		final ErrorCode code,
		final Set<ProjectActor> actors,
		final Set<ProjectFeature> features
	) {
		when(repository.findByTemplateKey(KEY)).thenReturn(Optional.empty());
		assertThatThrownBy(() -> service.create(null, new CreateProjectTemplateCommand(KEY, "개발", Methodology.WATERFALL,
			DepartmentType.SW, List.of("분석"), actors, features, List.of(), permissions)))
			.isInstanceOf(CustomException.class)
			.satisfies(e -> assertThat(((CustomException) e).getErrorCode()).isEqualTo(code));
	}

	private static UpdateProjectTemplateCommand updateCommand(final List<ActionPermissionChangeCommand> permissions) {
		return new UpdateProjectTemplateCommand(KEY, 0L, "개발 프로젝트", Methodology.WATERFALL, DepartmentType.SW,
			List.of("분석"), ACTORS, FEATURES, List.of(), permissions);
	}
}
