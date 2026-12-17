package org.wonik.coreviaai_be.domain.project.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationTargetType;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationType;
import org.wonik.coreviaai_be.domain.system.notification.service.NotificationService;
import org.wonik.coreviaai_be.domain.system.notification.service.command.PublishNotification;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.management.risk.service.OperationalRiskSettingsProvider;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** FR-PRJ-13 inactivity warning, archive, PM keep-active and restore operations. */
@Service
@RequiredArgsConstructor
public class ProjectInactivityService {

	private static final int ARCHIVE_RETENTION_DAYS = 365;
	private static final int DELETE_WARNING_DAYS = 30;
	private final ProjectRepository projectRepository;
	private final ProjectMemberRepository memberRepository;
	private final ProjectAccessPolicy accessPolicy;
	private final NotificationService notificationService;
	private final AuditLogger auditLogger;
	private final Clock clock;
	private final OperationalRiskSettingsProvider operationalRiskSettings;
	private final ProjectDataPurgeService projectDataPurgeService;

	@Transactional
	public void keepActive(final Long userId, final Long projectId) {
		final Project project = accessPolicy.getManagedProjectForUpdate(userId, projectId);
		project.recordActivity(clock.instant());
	}

	@Transactional
	public void restore(final Long userId, final Long projectId) {
		final Project project = projectRepository.findByIdForUpdate(projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		if (!accessPolicy.isPm(userId, projectId)) {
			throw new CustomException(ErrorCode.PROJECT_PM_ONLY);
		}
		if (project.getArchivedAt() == null) {
			throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
		}
		final Instant now = clock.instant();
		final Instant previousArchivedAt = project.getArchivedAt();
		project.restore(now);
		auditLogger.record(new AuditActor(userId, null), AuditAction.PROJECT_RESTORED,
			AuditTargetType.PROJECT, projectId, AuditChanges.create().change("archivedAt", previousArchivedAt, null)
				.value("restoredAt", now));
	}

	/** Runs once daily in UTC. A warning is sent once per inactive period; projects archive after the grace period. */
	@Scheduled(cron = "${app.project-inactivity.cron:0 15 0 * * *}", zone = "UTC")
	@Transactional
	public void processInactiveProjects() {
		final Instant now = clock.instant();
		final int inactivityDaysThreshold = operationalRiskSettings.inactiveProjectDays();
		final int graceDays = operationalRiskSettings.inactiveGraceDays();
		final Instant warningCutoff = now.minus(inactivityDaysThreshold, ChronoUnit.DAYS);
		for (Project project : projectRepository.findAllByArchivedAtIsNullAndLastActivityAtLessThanEqual(warningCutoff)) {
			final long inactiveDays = ChronoUnit.DAYS.between(project.getLastActivityAt(), now);
			if (inactiveDays >= (long) inactivityDaysThreshold + graceDays) {
				project.archive(now);
				auditLogger.record(new AuditActor(null, null), AuditAction.PROJECT_ARCHIVED,
					AuditTargetType.PROJECT, project.getId(), AuditChanges.create().value("archivedAt", now));
				continue;
			}
			if (project.getInactiveNotifiedAt() == null) {
				memberRepository.findAllByProjectIdAndActorOrderById(project.getId(), ProjectActor.PM).stream()
					.map(pm -> pm.getUserId()).distinct().forEach(pmUserId -> notificationService.publish(new PublishNotification(
						pmUserId, null, NotificationType.PROJECT_INACTIVE, project.getId(),
						NotificationTargetType.PROJECT, project.getId(), "notification.project.inactive.warning", Map.of())));
				project.markInactiveNotified(now);
				auditLogger.record(new AuditActor(null, null), AuditAction.PROJECT_INACTIVITY_WARNING_SENT,
					AuditTargetType.PROJECT, project.getId(), AuditChanges.create().value("notifiedAt", now));
			}
		}
		final Instant deleteWarningCutoff = now.minus(ARCHIVE_RETENTION_DAYS - DELETE_WARNING_DAYS, ChronoUnit.DAYS);
		for (Project project : projectRepository.findAllByArchivedAtLessThanEqualAndDeleteNotifiedAtIsNull(
			deleteWarningCutoff, ProjectStatus.COMPLETED)) {
			memberRepository.findAllByProjectIdAndActorOrderById(project.getId(), ProjectActor.PM).stream()
				.map(pm -> pm.getUserId()).distinct().forEach(pmUserId -> notificationService.publish(new PublishNotification(
					pmUserId, null, NotificationType.PROJECT_INACTIVE, project.getId(),
					NotificationTargetType.PROJECT, project.getId(), "notification.project.inactive.preDelete", Map.of("daysRemaining", DELETE_WARNING_DAYS))));
			project.markDeleteNotified(now);
			auditLogger.record(new AuditActor(null, null), AuditAction.PROJECT_DELETE_WARNING_SENT,
				AuditTargetType.PROJECT, project.getId(), AuditChanges.create().value("notifiedAt", now));
		}
		for (Project project : projectRepository.findPurgeableByArchivedAt(
			now.minus(ARCHIVE_RETENTION_DAYS, ChronoUnit.DAYS), ProjectStatus.COMPLETED)) {
			projectDataPurgeService.purge(project.getId());
			auditLogger.record(new AuditActor(null, null), AuditAction.PROJECT_DELETED,
				AuditTargetType.PROJECT, project.getId(), AuditChanges.create()
					.value("archivedAt", project.getArchivedAt()).value("deletedAt", now));
			projectRepository.delete(project);
		}
	}

	/** Count archived projects eligible for purge, excluding completed projects. */
	@Transactional(readOnly = true)
	public long countReadyForDeletion() {
		return projectRepository.findPurgeableByArchivedAt(
			clock.instant().minus(ARCHIVE_RETENTION_DAYS, ChronoUnit.DAYS), ProjectStatus.COMPLETED).size();
	}
}
