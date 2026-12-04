package org.wonik.coreviaai_be.domain.project.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActionPermission;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActorAssignment;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFeatureAssignment;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionDefaults;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectActionPermissionRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectActorAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;
import org.wonik.coreviaai_be.domain.project.service.result.ActionPermissionResult;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 액터별 행위 권한 매트릭스(FR-PRJ-15). 생성 시 기본 IT 템플릿 값을 채우고, PM만 바꿀 수 있다.
 * 바뀐 칸마다 변경 전후 값을 감사 로그(PROJECT_ACTOR_PERMISSION_CHANGED)에 남긴다.
 */
@Service
@RequiredArgsConstructor
public class ProjectActionPermissionService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate projectActionGate;
	private final ProjectActionPolicy actionPolicy;
	private final ProjectActionPermissionRepository permissionRepository;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectActorAssignmentRepository actorRepository;
	private final ProjectPhaseRepository phaseRepository;
	private final AuditLogger auditLogger;
	private final EntityManager entityManager;

	/** 프로젝트 생성 시 호출한다. 모든 (액터, 행위) 조합에 기본값을 한 행씩 넣는다. */
	@Transactional
	public void initializeDefaults(
		final Long projectId,
		final List<ActionPermissionChangeCommand> templatePermissions,
		final List<ActionPermissionChangeCommand> changes
	) {
		final Map<String, ActionPermissionChangeCommand> overrides = changes.stream().collect(Collectors.toMap(
			change -> change.actor() + ":" + change.action(), change -> change));
		final List<ProjectActionPermission> rows = new ArrayList<>();
		for (final ProjectAction action : ProjectAction.values()) {
			for (final ProjectActor actor : ProjectActor.values()) {
				final ActionPermissionChangeCommand override = overrides.get(actor + ":" + action);
				rows.add(ProjectActionPermission.of(projectId, actor, action,
					override == null ? ProjectActionDefaults.templateScopeOf(actor, action, templatePermissions)
						: override.scope()));
			}
		}
		permissionRepository.saveAll(rows);
	}

	@Transactional(readOnly = true)
	public List<ActionPermissionResult> findMatrix(final Long viewerId, final Long projectId) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		return permissionRepository.findAllByProjectIdOrderById(projectId).stream()
			.map(ActionPermissionResult::from)
			.toList();
	}

	@Transactional
	public void update(final AuditActor actor, final Long projectId, final List<ActionPermissionChangeCommand> changes) {
		final Project project = accessPolicy.getManagedProjectForUpdate(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.PERMISSION_MANAGE);
		final Set<ProjectFeature> enabledFeatures = featureRepository.findAllByProjectIdOrderById(projectId).stream()
			.map(ProjectFeatureAssignment::getFeature)
			.collect(Collectors.toSet());
		final Set<ProjectActor> assignedActors = new HashSet<>(
			actorRepository.findAllByProjectIdOrderById(projectId).stream()
				.map(ProjectActorAssignment::getActor)
				.toList()
		);
		assignedActors.add(ProjectActor.PM);

		final Set<String> requested = new HashSet<>();
		final List<Map<String, Object>> diffs = new ArrayList<>();
		for (final ActionPermissionChangeCommand change : changes) {
			if (!requested.add(change.actor() + ":" + change.action())) {
				throw new CustomException(ErrorCode.DUPLICATE_ACTION_PERMISSION);
			}
			if (!assignedActors.contains(change.actor())) {
				throw new CustomException(ErrorCode.ACTOR_NOT_AVAILABLE);
			}
			actionPolicy.validateChange(change.action(), change.actor(), change.scope(), enabledFeatures);
			if (change.action() == ProjectAction.DELIVERABLE_REVIEW && change.scope() != ProjectPermissionScope.ALL
				&& phaseRepository.findAllByProjectIdOrderByPhaseOrder(projectId).stream()
					.anyMatch(phase -> phase.getGateApproverActor() == change.actor())) {
				throw new CustomException(ErrorCode.GATE_APPROVER_REQUIRED);
			}
			final ProjectActionPermission row = permissionRepository
				.findByProjectIdAndActorAndAction(projectId, change.actor(), change.action())
				.orElseThrow(() -> new CustomException(ErrorCode.ACTION_PERMISSION_NOT_FOUND));
			if (row.getScope() == change.scope()) {
				continue;
			}
			diffs.add(Map.of(
				"actor", change.actor(),
				"action", change.action(),
				"before", row.getScope(),
				"after", change.scope()
			));
			row.changeScope(change.scope());
		}
		if (diffs.isEmpty()) {
			return;
		}
		entityManager.lock(project, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
		auditLogger.record(actor, AuditAction.PROJECT_ACTOR_PERMISSION_CHANGED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("changes", diffs));
	}
}
