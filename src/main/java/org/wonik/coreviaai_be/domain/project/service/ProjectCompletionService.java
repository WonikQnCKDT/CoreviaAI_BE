package org.wonik.coreviaai_be.domain.project.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 완료·다시 진행(SCRUM-133). 권한은 단계 시작·완료와 같다(PM + 설정 변경 행위 권한, 보관 프로젝트 불가).
 * 이미 목표 상태면 version을 보지 않고 아무것도 바꾸지 않는다(재전송 멱등). 완료 조건은 삭제(FR-PRJ-18)와 같이
 * 완료되지 않은 말단 업무가 없는 것이며, 단계 상태는 보지 않는다. 상태가 바뀌면 @Version으로 version이 오른다.
 */
@Service
@RequiredArgsConstructor
public class ProjectCompletionService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate projectActionGate;
	private final WbsTaskRepository wbsTaskRepository;
	private final AuditLogger auditLogger;

	@Transactional
	public void complete(final AuditActor actor, final Long projectId, final long version) {
		final Project project = getManagedProject(actor, projectId);
		if (project.getStatus() == ProjectStatus.COMPLETED) {
			return;
		}
		requireVersion(project, version);
		if (wbsTaskRepository.countOpenLeafTasks(projectId, WbsTaskStatus.DONE) > 0) {
			throw new CustomException(ErrorCode.PROJECT_HAS_ACTIVE_TASKS);
		}
		final ProjectStatus before = project.getStatus();
		project.complete();
		recordStatusChange(actor, projectId, AuditAction.PROJECT_COMPLETED, before, project.getStatus());
	}

	@Transactional
	public void reopen(final AuditActor actor, final Long projectId, final long version) {
		final Project project = getManagedProject(actor, projectId);
		if (project.getStatus() != ProjectStatus.COMPLETED) {
			return;
		}
		requireVersion(project, version);
		final ProjectStatus before = project.getStatus();
		project.reopen();
		recordStatusChange(actor, projectId, AuditAction.PROJECT_REOPENED, before, project.getStatus());
	}

	private Project getManagedProject(final AuditActor actor, final Long projectId) {
		final Project project = accessPolicy.getManagedProjectForUpdate(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.PROJECT_SETTINGS);
		return project;
	}

	private static void requireVersion(final Project project, final long version) {
		if (project.getVersion() != version) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
		}
	}

	private void recordStatusChange(final AuditActor actor, final Long projectId, final AuditAction action,
		final ProjectStatus before, final ProjectStatus after) {
		auditLogger.record(actor, action, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().change("status", before.name(), after.name()));
	}
}
