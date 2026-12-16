package org.wonik.coreviaai_be.domain.project.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** FR-PRJ-18: PM이 자기 프로젝트를 소프트 삭제한다. 완료되지 않은 업무가 남아 있으면 삭제하지 않는다. */
@Service
@RequiredArgsConstructor
public class ProjectDeletionService {

	private final ProjectAccessPolicy accessPolicy;
	private final WbsTaskRepository wbsTaskRepository;
	private final AuditLogger auditLogger;
	private final Clock clock;

	@Transactional
	public void delete(final Long userId, final Long projectId) {
		final Project project = accessPolicy.getPmProjectForDeletion(userId, projectId);
		if (wbsTaskRepository.countOpenLeafTasks(projectId, WbsTaskStatus.DONE) > 0) {
			throw new CustomException(ErrorCode.PROJECT_HAS_ACTIVE_TASKS);
		}
		final var now = clock.instant();
		project.markDeleted(now);
		auditLogger.record(new AuditActor(userId, null), AuditAction.PROJECT_SOFT_DELETED,
			AuditTargetType.PROJECT, projectId, AuditChanges.create().value("deletedAt", now));
	}
}
