package org.wonik.coreviaai_be.domain.system.notification.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationTargetType;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationType;
import org.wonik.coreviaai_be.domain.system.notification.repository.NotificationRepository;
import org.wonik.coreviaai_be.domain.system.notification.service.command.PublishNotification;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskReasonCode;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskTargetType;
import org.wonik.coreviaai_be.domain.management.risk.service.result.DetectedRisk;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.time.BusinessCalendar;

import lombok.RequiredArgsConstructor;

/**
 * 일정 지연 감지(FR-AIR-01) 결과를 인앱 알림(FR-NTF-01, RISK_UP)으로 보낸다.
 * 작업은 담당자에게, 담당자가 없거나 마일스톤이면 PM에게 보낸다.
 * 같은 날 같은 수신자·대상은 한 건만 남긴다.
 */
@Service
@RequiredArgsConstructor
public class DelayRiskNotificationPublisher {

	static final String MESSAGE_KEY = "notification.riskUp";

	private static final Set<RiskReasonCode> DELAY_REASONS = EnumSet.of(
		RiskReasonCode.OVERDUE,
		RiskReasonCode.PROGRESS_BEHIND,
		RiskReasonCode.PREDECESSOR_DELAY,
		RiskReasonCode.MILESTONE_AT_RISK
	);

	private final WbsTaskRepository taskRepository;
	private final MilestoneRepository milestoneRepository;
	private final ProjectMemberRepository memberRepository;
	private final NotificationRepository notificationRepository;
	private final NotificationService notificationService;

	public void publish(final List<DetectedRisk> detected, final LocalDate today) {
		if (detected == null || detected.isEmpty()) {
			return;
		}
		final Map<String, DetectedRisk> unique = new LinkedHashMap<>();
		for (final DetectedRisk risk : detected) {
			if (risk.targetId() == null || !DELAY_REASONS.contains(risk.reasonCode())) {
				continue;
			}
			unique.putIfAbsent(risk.targetType().name() + ":" + risk.targetId(), risk);
		}
		if (unique.isEmpty()) {
			return;
		}
		final Instant from = today.atStartOfDay(BusinessCalendar.ZONE).toInstant();
		final Map<Long, WbsTask> tasks = tasksOf(unique.values());
		final Map<Long, Milestone> milestones = milestonesOf(unique.values());
		final Map<Long, List<Long>> pmIds = new LinkedHashMap<>();
		for (final DetectedRisk risk : unique.values()) {
			if (risk.targetType() == RiskTargetType.TASK) {
				notifyTask(risk, tasks.get(risk.targetId()), from, pmIds);
			} else if (risk.targetType() == RiskTargetType.MILESTONE) {
				final Milestone milestone = milestones.get(risk.targetId());
				final String name = milestone == null ? "" : milestone.getName();
				for (final Long pmId : pmIds.computeIfAbsent(risk.projectId(), this::pmIdsOf)) {
					send(pmId, risk, NotificationTargetType.PROJECT, risk.projectId(), name, from);
				}
			}
		}
	}

	private void notifyTask(
		final DetectedRisk risk,
		final WbsTask task,
		final Instant from,
		final Map<Long, List<Long>> pmIds
	) {
		if (task == null) {
			return;
		}
		if (!task.getAssigneeUserIds().isEmpty()) {
			for (final Long assigneeUserId : task.getAssigneeUserIds()) {
				send(assigneeUserId, risk, NotificationTargetType.TASK, task.getId(), task.getName(), from);
			}
			return;
		}
		for (final Long pmId : pmIds.computeIfAbsent(risk.projectId(), this::pmIdsOf)) {
			send(pmId, risk, NotificationTargetType.TASK, task.getId(), task.getName(), from);
		}
	}

	private void send(
		final Long recipientUserId,
		final DetectedRisk risk,
		final NotificationTargetType targetType,
		final Long targetId,
		final String targetName,
		final Instant from
	) {
		if (recipientUserId == null) {
			return;
		}
		final boolean alreadySent = notificationRepository
			.existsByRecipientUserIdAndNotificationTypeAndTargetTypeAndTargetIdAndCreatedAtGreaterThanEqual(
				recipientUserId, NotificationType.RISK_UP, targetType, targetId, from);
		if (alreadySent) {
			return;
		}
		notificationService.publish(new PublishNotification(
			recipientUserId,
			null,
			NotificationType.RISK_UP,
			risk.projectId(),
			targetType,
			targetId,
			MESSAGE_KEY,
			Map.of("targetName", targetName == null ? "" : targetName, "reason", risk.reasonCode().name())
		));
	}

	private Map<Long, WbsTask> tasksOf(final Iterable<DetectedRisk> risks) {
		final List<Long> ids = new java.util.ArrayList<>();
		for (final DetectedRisk risk : risks) {
			if (risk.targetType() == RiskTargetType.TASK) {
				ids.add(risk.targetId());
			}
		}
		if (ids.isEmpty()) {
			return Map.of();
		}
		final Map<Long, WbsTask> tasks = new LinkedHashMap<>();
		taskRepository.findAllById(ids).forEach(task -> tasks.put(task.getId(), task));
		return tasks;
	}

	private Map<Long, Milestone> milestonesOf(final Iterable<DetectedRisk> risks) {
		final List<Long> ids = new java.util.ArrayList<>();
		for (final DetectedRisk risk : risks) {
			if (risk.targetType() == RiskTargetType.MILESTONE) {
				ids.add(risk.targetId());
			}
		}
		if (ids.isEmpty()) {
			return Map.of();
		}
		final Map<Long, Milestone> milestones = new LinkedHashMap<>();
		milestoneRepository.findAllById(ids).forEach(milestone -> milestones.put(milestone.getId(), milestone));
		return milestones;
	}

	private List<Long> pmIdsOf(final Long projectId) {
		return memberRepository.findAllByProjectIdAndActorOrderById(projectId, ProjectActor.PM).stream()
			.map(member -> member.getUserId())
			.distinct()
			.toList();
	}
}
