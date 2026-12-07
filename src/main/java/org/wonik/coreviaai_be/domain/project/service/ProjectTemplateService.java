package org.wonik.coreviaai_be.domain.project.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.dto.request.CreateProjectRequest;
import org.wonik.coreviaai_be.domain.project.dto.response.CreationOptionsResponse;
import org.wonik.coreviaai_be.domain.project.dto.response.ProjectTemplateResponse;
import org.wonik.coreviaai_be.domain.project.dto.response.TemplateOptionResponse;
import org.wonik.coreviaai_be.domain.project.entity.ProjectTemplateDefinition;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectTemplate;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectTemplateRepository;
import org.wonik.coreviaai_be.domain.project.policy.ProjectFeaturePolicy;
import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;
import org.wonik.coreviaai_be.domain.project.service.command.CreateProjectTemplateCommand;
import org.wonik.coreviaai_be.domain.project.service.command.UpdateProjectTemplateCommand;
import org.wonik.coreviaai_be.domain.project.service.result.TemplateDefaults;
import org.wonik.coreviaai_be.domain.project.service.result.TemplateDefaults.RequiredDeliverable;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import lombok.RequiredArgsConstructor;

/**
 * 템플릿 기본값(FR-PRJ-09). 조회는 생성 화면이 쓰고, 수정은 시스템 관리자만 한다.
 * 프로젝트 행을 갱신하지 않으므로 수정은 이후 생성에만 적용된다.
 * 템플릿 기본 권한(SCRUM-188)은 템플릿에 명시한 (액터, 행위) 칸만 저장하고, 나머지는 공통 기본값을 따른다.
 */
@Service
@RequiredArgsConstructor
public class ProjectTemplateService {

	static final String ACTIVE = "ACTIVE";

	private final ProjectTemplateRepository templateRepository;
	private final AuditLogger auditLogger;
	private final JsonMapper jsonMapper;
	private final ProjectActionPolicy actionPolicy;

	@Transactional(readOnly = true)
	public CreationOptionsResponse creationOptions() {
		final List<TemplateOptionResponse> templates = templateRepository.findAllByStatusOrderByIdAsc(ACTIVE).stream()
			.map(template -> TemplateOptionResponse.from(template, readConfig(template)))
			.toList();
		return CreationOptionsResponse.of(templates);
	}

	@Transactional(readOnly = true)
	public List<String> defaultPhases(final String template) {
		return readConfig(requireActiveTemplate(template)).phases();
	}

	@Transactional(readOnly = true)
	public Methodology defaultMethodology(final String template) {
		return requireActiveTemplate(template).getMethodology();
	}

	/** 생성 시 이 템플릿이 명시한 (액터, 행위) 권한. 목록에 없는 칸은 공통 기본값을 쓴다. */
	@Transactional(readOnly = true)
	public List<ActionPermissionChangeCommand> defaultPermissions(final String template) {
		return readConfig(requireActiveTemplate(template)).permissions();
	}

	private ProjectTemplateDefinition requireActiveTemplate(final String template) {
		final ProjectTemplateDefinition definition = requireTemplate(template);
		if (!ACTIVE.equals(definition.getStatus())) {
			throw new CustomException(ErrorCode.TEMPLATE_NOT_FOUND);
		}
		return definition;
	}

	@Transactional(readOnly = true)
	public List<ProjectTemplateResponse> findAll() {
		return templateRepository.findAllByStatusOrderByIdAsc(ACTIVE).stream()
			.map(template -> ProjectTemplateResponse.from(template, readConfig(template)))
			.toList();
	}

	@Transactional
	public ProjectTemplateResponse update(final AuditActor actor, final UpdateProjectTemplateCommand command) {
		final ProjectTemplateDefinition template = templateRepository.findByTemplateKeyForUpdate(command.templateKey())
			.orElseThrow(() -> new CustomException(ErrorCode.TEMPLATE_NOT_FOUND));
		if (template.getVersion() != command.version()) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
		}
		final TemplateDefaults before = readConfig(template);
		// defaultPermissions가 null이면 기존 명시 설정을 유지한다. 목록을 주면 그 목록으로 명시 설정 전체를 바꾼다.
		final List<ActionPermissionChangeCommand> permissions = command.defaultPermissions() == null
			? before.permissions()
			: command.defaultPermissions();
		final TemplateDefaults after = validate(command, permissions);
		final String beforeName = template.getName();
		final Methodology beforeMethodology = template.getMethodology();
		template.replaceDefaults(
			command.name().strip(),
			command.methodology(),
			command.departmentType(),
			writeConfig(after)
		);
		auditLogger.record(actor, AuditAction.PROJECT_TEMPLATE_CHANGED, AuditTargetType.PROJECT_TEMPLATE, template.getId(),
			AuditChanges.create()
				.value("templateKey", template.getTemplateKey())
				.change("name", beforeName, template.getName())
				.change("methodology", beforeMethodology, template.getMethodology())
				.change("phaseCount", before.phases().size(), after.phases().size())
				.change("defaultPermissionCount", before.permissions().size(), after.permissions().size()));
		return ProjectTemplateResponse.from(template, after);
	}

	@Transactional
	public ProjectTemplateResponse create(final AuditActor actor, final CreateProjectTemplateCommand command) {
		if (templateRepository.findByTemplateKey(command.templateKey()).isPresent()) {
			throw new CustomException(ErrorCode.TEMPLATE_KEY_DUPLICATED);
		}
		final TemplateDefaults defaults = validate(command.toValidationCommand(), command.defaultPermissions());
		final ProjectTemplateDefinition template = templateRepository.save(ProjectTemplateDefinition.create(
			command.templateKey(),
			command.name().strip(),
			command.methodology(),
			command.departmentType(),
			writeConfig(defaults),
			ACTIVE
		));
		auditLogger.record(actor, AuditAction.PROJECT_TEMPLATE_CREATED, AuditTargetType.PROJECT_TEMPLATE,
			template.getId(),
			AuditChanges.create()
				.value("templateKey", template.getTemplateKey())
				.value("methodology", template.getMethodology())
				.value("phaseCount", defaults.phases().size())
				.value("defaultPermissionCount", defaults.permissions().size()));
		return ProjectTemplateResponse.from(template, defaults);
	}

	private ProjectTemplateDefinition requireTemplate(final String templateKey) {
		return templateRepository.findByTemplateKey(templateKey)
			.orElseThrow(() -> new CustomException(ErrorCode.TEMPLATE_NOT_FOUND));
	}

	private TemplateDefaults validate(
		final UpdateProjectTemplateCommand command,
		final List<ActionPermissionChangeCommand> permissions
	) {
		if (!command.methodology().isEnabled()) {
			throw new CustomException(ErrorCode.METHODOLOGY_NOT_AVAILABLE);
		}
		if (command.departmentType() != null && !command.departmentType().isEnabled()) {
			throw new CustomException(ErrorCode.DEPARTMENT_TYPE_NOT_AVAILABLE);
		}
		if (!command.actors().contains(ProjectActor.PM)) {
			throw new CustomException(ErrorCode.PM_ACTOR_REQUIRED);
		}
		for (final ProjectActor actor : command.actors()) {
			final boolean allowed = command.departmentType() == null
				? actor.isCommon()
				: actor.selectableFor(command.departmentType());
			if (!allowed) {
				throw new CustomException(ErrorCode.ACTOR_NOT_AVAILABLE);
			}
		}
		final List<String> phases = normalizePhases(command.phases());
		// 빈 템플릿은 단계를 가질 수 없다. 저장된 단계가 있으면 그 뒤 생성되는 빈 템플릿 프로젝트에 단계가 생긴다(SCRUM-173).
		if (ProjectTemplate.EMPTY_KEY.equals(command.templateKey()) && !phases.isEmpty()) {
			throw new CustomException(ErrorCode.INVALID_TEMPLATE_CONFIG);
		}
		final boolean hasPhases = !phases.isEmpty();
		ProjectFeaturePolicy.validate(command.features(), hasPhases);
		final List<RequiredDeliverable> deliverables = normalizeDeliverables(command.requiredDeliverables(), phases);
		return new TemplateDefaults(
			phases,
			command.actors().stream().sorted().toList(),
			command.features().stream().sorted().toList(),
			deliverables,
			normalizePermissions(permissions, command.actors(), command.features())
		);
	}

	/**
	 * 템플릿 기본 권한 한 칸씩 검증한다. 대상 액터는 템플릿 액터여야 하고, 같은 (액터, 행위)는 한 번만 쓴다.
	 * PM 필수·PM 전용·산출물 승인 규칙과 기능 활성 여부는 프로젝트 행위 권한 설정과 같은 판정을 쓴다.
	 */
	private List<ActionPermissionChangeCommand> normalizePermissions(
		final List<ActionPermissionChangeCommand> permissions,
		final Set<ProjectActor> actors,
		final Set<ProjectFeature> features
	) {
		final Set<String> seen = new HashSet<>();
		final List<ActionPermissionChangeCommand> normalized = new ArrayList<>(permissions.size());
		for (final ActionPermissionChangeCommand permission : permissions) {
			if (!seen.add(permission.actor() + ":" + permission.action())) {
				throw new CustomException(ErrorCode.DUPLICATE_ACTION_PERMISSION);
			}
			if (!actors.contains(permission.actor())) {
				throw new CustomException(ErrorCode.ACTOR_NOT_AVAILABLE);
			}
			actionPolicy.validateChange(permission.action(), permission.actor(), permission.scope(), features);
			normalized.add(permission);
		}
		normalized.sort(Comparator.comparing(ActionPermissionChangeCommand::actor)
			.thenComparing(ActionPermissionChangeCommand::action));
		return List.copyOf(normalized);
	}

	private static List<String> normalizePhases(final List<String> phases) {
		if (phases.size() > CreateProjectRequest.MAX_PHASES) {
			throw new CustomException(ErrorCode.INVALID_TEMPLATE_CONFIG);
		}
		final List<String> normalized = new ArrayList<>();
		final Set<String> seen = new HashSet<>();
		for (final String phase : phases) {
			final String name = phase.strip();
			if (name.isEmpty() || name.length() > CreateProjectRequest.MAX_PHASE_NAME_LENGTH || !seen.add(name)) {
				throw new CustomException(ErrorCode.INVALID_TEMPLATE_CONFIG);
			}
			normalized.add(name);
		}
		return List.copyOf(normalized);
	}

	private static List<RequiredDeliverable> normalizeDeliverables(
		final List<RequiredDeliverable> deliverables,
		final List<String> phases
	) {
		final Set<String> phaseNames = new LinkedHashSet<>(phases);
		final Set<String> seen = new HashSet<>();
		final List<RequiredDeliverable> normalized = new ArrayList<>();
		for (final RequiredDeliverable deliverable : deliverables) {
			final String phaseName = deliverable.phaseName().strip();
			final String name = deliverable.name().strip();
			if (phaseName.isEmpty() || name.isEmpty() || name.length() > CreateProjectRequest.MAX_PHASE_NAME_LENGTH
				|| !phaseNames.contains(phaseName) || !seen.add(phaseName + "\n" + name)) {
				throw new CustomException(ErrorCode.INVALID_TEMPLATE_CONFIG);
			}
			normalized.add(new RequiredDeliverable(phaseName, name));
		}
		return List.copyOf(normalized);
	}

	private TemplateDefaults readConfig(final ProjectTemplateDefinition template) {
		try {
			final StoredConfig stored = jsonMapper.readValue(template.getDefaultConfig(), StoredConfig.class);
			return new TemplateDefaults(
				stored.phases() == null ? List.of() : List.copyOf(stored.phases()),
				enumsOf(stored.actors(), ProjectActor.class),
				enumsOf(stored.features(), ProjectFeature.class),
				stored.requiredDeliverables() == null ? List.of() : stored.requiredDeliverables().stream()
					.map(item -> new RequiredDeliverable(item.phaseName(), item.name()))
					.toList(),
				permissionsOf(stored.permissions())
			);
		} catch (final JacksonException | IllegalArgumentException exception) {
			throw new CustomException(ErrorCode.INVALID_TEMPLATE_CONFIG, exception);
		}
	}

	private String writeConfig(final TemplateDefaults defaults) {
		return jsonMapper.writeValueAsString(new StoredConfig(
			defaults.phases(),
			defaults.actors().stream().map(Enum::name).toList(),
			defaults.features().stream().map(Enum::name).toList(),
			defaults.requiredDeliverables().stream()
				.map(item -> new StoredDeliverable(item.phaseName(), item.name()))
				.toList(),
			defaults.permissions().stream()
				.map(item -> new StoredPermission(item.actor().name(), item.action().name(), item.scope().name()))
				.toList()
		));
	}

	private static List<ActionPermissionChangeCommand> permissionsOf(final List<StoredPermission> stored) {
		if (stored == null) {
			return List.of();
		}
		return stored.stream()
			.map(item -> new ActionPermissionChangeCommand(
				ProjectActor.valueOf(item.actor()),
				ProjectAction.valueOf(item.action()),
				ProjectPermissionScope.valueOf(item.scope())))
			.toList();
	}

	private static <E extends Enum<E>> List<E> enumsOf(final List<String> names, final Class<E> type) {
		if (names == null) {
			return List.of();
		}
		return names.stream().map(name -> Enum.valueOf(type, name)).toList();
	}

	private record StoredConfig(
		List<String> phases,
		List<String> actors,
		List<String> features,
		List<StoredDeliverable> requiredDeliverables,
		List<StoredPermission> permissions
	) {
	}

	private record StoredDeliverable(String phaseName, String name) {
	}

	private record StoredPermission(String actor, String action, String scope) {
	}
}
