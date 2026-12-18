package org.wonik.coreviaai_be.domain.management.missingtask.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.ActionItem;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.feature.meeting.repository.ActionItemRepository;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskFinding;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskReason;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskTargetType;
import org.wonik.coreviaai_be.domain.management.missingtask.policy.MissingTaskRules;
import org.wonik.coreviaai_be.domain.management.missingtask.repository.MissingTaskFindingRepository;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationTargetType;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationType;
import org.wonik.coreviaai_be.domain.system.notification.service.NotificationService;
import org.wonik.coreviaai_be.domain.system.notification.service.command.PublishNotification;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMemberActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberActorRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.TaskHistoryRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogTaskRepository;
import org.wonik.global.common.time.BusinessCalendar;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트의 오늘 누락 의심을 지우고 다시 넣는다(FR-TSK-11). 다른 날짜는 남긴다.
 * 새로 생긴 건만 담당자와 PM에게 알린다. 스케줄러라 actor는 null이다.
 */
@Service
@RequiredArgsConstructor
public class MissingTaskRefreshService {

	static final String MESSAGE_KEY = "notification.missingTask";

	private final WbsTaskRepository taskRepository;
	private final TaskHistoryRepository historyRepository;
	private final WorklogTaskRepository worklogTaskRepository;
	private final ActionItemRepository actionItemRepository;
	private final MissingTaskFindingRepository findingRepository;
	private final ProjectMemberRepository memberRepository;
	private final ProjectMemberActorRepository memberActorRepository;
	private final NotificationService notificationService;
	private final Clock clock;

	@Transactional
	public void refresh(final Long projectId) {
		final LocalDate today = BusinessCalendar.today(clock);
		final Instant now = clock.instant();
		final List<MissingTaskFinding> existing = findingRepository.findAllByProjectIdAndDetectedOn(projectId, today);
		final Set<String> previous = new LinkedHashSet<>();
		for (final MissingTaskFinding finding : existing) {
			previous.add(key(finding.getReason(), finding.getTargetType(), finding.getTargetId()));
		}

		final List<Fresh> fresh = new ArrayList<>();
		collectTasks(projectId, today, now, fresh);
		collectActionItems(projectId, today, now, fresh);

		findingRepository.deleteAll(existing);
		findingRepository.flush();
		findingRepository.saveAll(fresh.stream().map(Fresh::finding).toList());
		findingRepository.flush();
		notifyNew(projectId, previous, fresh);
	}

	private void collectTasks(
		final Long projectId,
		final LocalDate today,
		final Instant now,
		final List<Fresh> fresh
	) {
		final List<WbsTask> tasks = taskRepository.findAllByProjectIdOrderBySortOrderAscIdAsc(projectId);
		final Map<Long, LocalDate> latest = latestRecordDates(tasks);
		for (final WbsTask task : tasks) {
			LocalDate anchor = latest.get(task.getId());
			if (anchor == null && task.getCreatedAt() != null) {
				anchor = LocalDate.ofInstant(task.getCreatedAt(), BusinessCalendar.ZONE);
			}
			final List<MissingTaskReason> reasons = MissingTaskRules.evaluateTask(
				projectId,
				task.getId(),
				task.getStatus(),
				task.getAssigneeUserIds().stream().sorted().findFirst().orElse(null),
				task.getEndDate(),
				anchor,
				today
			);
			for (final MissingTaskReason reason : reasons) {
				final Map<String, Object> params = new LinkedHashMap<>();
				params.put("reason", reason.name());
				params.put("taskName", task.getName());
				fresh.add(new Fresh(
					MissingTaskFinding.of(
						projectId,
						reason,
						MissingTaskTargetType.TASK,
						task.getId(),
						task.getAssigneeUserIds().stream().sorted().findFirst().orElse(null),
						today,
						now
					),
					params,
					task.getAssigneeUserIds(),
					NotificationTargetType.TASK,
					task.getId(),
					reason
				));
			}
		}
	}

	private void collectActionItems(
		final Long projectId,
		final LocalDate today,
		final Instant now,
		final List<Fresh> fresh
	) {
		final List<ActionItem> items = actionItemRepository.findOpenUnregistered(projectId, ActionItemStatus.OPEN);
		for (final ActionItem item : items) {
			if (!MissingTaskRules.unregisteredActionItem(item.getStatus(), item.getTaskId())) {
				continue;
			}
			final Map<String, Object> params = new LinkedHashMap<>();
			params.put("reason", MissingTaskReason.ACTION_ITEM_UNREGISTERED.name());
			params.put("contentLength", item.getContent() == null ? 0 : item.getContent().length());
			fresh.add(new Fresh(
				MissingTaskFinding.of(
					projectId,
					MissingTaskReason.ACTION_ITEM_UNREGISTERED,
					MissingTaskTargetType.ACTION_ITEM,
					item.getId(),
					item.getAssigneeUserId(),
					today,
					now
				),
				params,
				item.getAssigneeUserId() == null ? Set.of() : Set.of(item.getAssigneeUserId()),
				NotificationTargetType.ACTION_ITEM,
				item.getId(),
				MissingTaskReason.ACTION_ITEM_UNREGISTERED
			));
		}
	}

	private Map<Long, LocalDate> latestRecordDates(final List<WbsTask> tasks) {
		if (tasks.isEmpty()) {
			return Map.of();
		}
		final List<Long> ids = tasks.stream().map(WbsTask::getId).toList();
		final Map<Long, LocalDate> latest = new HashMap<>();
		for (final WorklogTaskRepository.TaskLogDate row : worklogTaskRepository.latestLogDates(ids)) {
			latest.put(row.getTaskId(), row.getLogDate());
		}
		for (final TaskHistoryRepository.TaskActivityAt row : historyRepository.latestActivity(ids)) {
			if (row.getOccurredAt() == null) {
				continue;
			}
			final LocalDate day = LocalDate.ofInstant(row.getOccurredAt(), BusinessCalendar.ZONE);
			latest.merge(row.getTaskId(), day, (left, right) -> left.isAfter(right) ? left : right);
		}
		return latest;
	}

	private void notifyNew(final Long projectId, final Set<String> previous, final List<Fresh> fresh) {
		final List<Long> pmIds = pmUserIds(projectId);
		for (final Fresh item : fresh) {
			if (previous.contains(key(item.reason(), item.finding().getTargetType(), item.targetId()))) {
				continue;
			}
			final Set<Long> recipients = new LinkedHashSet<>();
			recipients.addAll(item.assigneeUserIds());
			recipients.addAll(pmIds);
			for (final Long recipient : recipients) {
				notificationService.publish(new PublishNotification(
					recipient,
					null,
					NotificationType.MISSING_TASK,
					projectId,
					item.notificationTarget(),
					item.targetId(),
					MESSAGE_KEY,
					item.params()
				));
			}
		}
	}

	private List<Long> pmUserIds(final Long projectId) {
		final List<ProjectMember> members = memberRepository.findAllByProjectIdOrderById(projectId);
		if (members.isEmpty()) {
			return List.of();
		}
		final List<Long> memberIds = members.stream().map(ProjectMember::getId).toList();
		final Map<Long, List<ProjectActor>> extras = new HashMap<>();
		for (final ProjectMemberActor row : memberActorRepository.findAllByProjectMemberIdIn(memberIds)) {
			extras.computeIfAbsent(row.getProjectMemberId(), ignored -> new ArrayList<>()).add(row.getActor());
		}
		final List<Long> pmIds = new ArrayList<>();
		for (final ProjectMember member : members) {
			final List<ProjectActor> assigned = extras.get(member.getId());
			final List<ProjectActor> actors = assigned == null || assigned.isEmpty()
				? List.of(member.getActor())
				: assigned;
			if (actors.contains(ProjectActor.PM)) {
				pmIds.add(member.getUserId());
			}
		}
		return pmIds;
	}

	private static String key(
		final MissingTaskReason reason,
		final MissingTaskTargetType targetType,
		final Long targetId
	) {
		return reason.name() + ':' + targetType.name() + ':' + targetId;
	}

	private record Fresh(
		MissingTaskFinding finding,
		Map<String, Object> params,
		Set<Long> assigneeUserIds,
		NotificationTargetType notificationTarget,
		Long targetId,
		MissingTaskReason reason
	) {
	}
}
