package org.wonik.coreviaai_be.domain.feature.wbs.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationTargetType;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationType;
import org.wonik.coreviaai_be.domain.system.notification.service.NotificationService;
import org.wonik.coreviaai_be.domain.system.notification.service.command.PublishNotification;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.project.service.ProjectActivityRecorder;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcQueue;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskAttributes;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskSnapshot;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsEditor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsTaskAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsTaskRules;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.BoardColumnRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsDependencyRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.CreateWbsTaskCommand;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.MoveWbsTaskCommand;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.UpdateWbsTaskCommand;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTaskChange;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTaskItem;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTreeNode;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;

import lombok.RequiredArgsConstructor;

/**
 * 계층형 WBS(FR-WBS-01): 트리 조회, 작업·하위작업 등록·수정·이동·삭제.
 * <p>
 * 계층은 작업(parent NULL) > 하위작업 2단계다(04. WBS·일정 ERD). 하위작업 아래에는 만들거나 옮길 수 없다.
 * 하위작업이 바뀌면(등록, 기간 수정, 이동, 삭제) 같은 트랜잭션에서 상위 작업 기간을 하위작업 기간으로 다시 맞춘다.
 * <p>
 * 동시성: 모든 변경은 프로젝트 행을 잠그고 시작한다(WbsTaskAccessPolicy#getEditor). 수정·이동은 요청의 version이
 * 현재 값과 다르면 409 CONCURRENT_MODIFICATION으로 거부한다. 같은 결과가 이미 반영된 재전송(같은 값 수정, 같은 위치 이동)은
 * version을 보지 않고 그대로 성공한다(멱등).
 * <p>
 * 상태(status)는 등록 시 TODO이고 칸반 보드의 대기 상태 첫 컬럼에 놓는다. 상태는 이 API로 바꾸지 않는다(칸반 카드 이동, BoardService). 업무 상세 필드 수정은 TaskDetailService(FR-TSK-01).
 * <p>
 * 변경 이력(FR-TSK-01): 등록·기본 필드 수정·이동·삭제와 그에 따른 상위 기간 산출을 같은 트랜잭션에서
 * {@link TaskHistoryRecorder}로 남긴다(형제 순서 재정렬은 이력을 남기지 않는다).
 */
@Service
@RequiredArgsConstructor
public class WbsTaskService {

	/** 프로젝트당 WBS 항목(작업 + 하위작업) 상한. NFR-02(작업 1,000건 렌더링)의 2배로, 트리를 한 번에 돌려줄 수 있는 크기다. */
	public static final int MAX_ITEMS_PER_PROJECT = 2000;

	private final RiskRecalcQueue riskRecalcQueue;

	private final WbsTaskAccessPolicy accessPolicy;
	private final WbsTaskRules rules;
	private final ProjectPhaseRepository phaseRepository;
	private final WbsTaskRepository taskRepository;
	private final WorklogTaskRepository worklogTasks;
	private final WbsDependencyRepository dependencyRepository;
	private final MilestoneTaskRepository milestoneTaskRepository;
	private final BoardColumnRepository boardColumnRepository;
	private final WbsTreeReader treeReader;
	private final TaskHistoryRecorder historyRecorder;
	private final AuditLogger auditLogger;
	private final NotificationService notificationService;
	private final ProjectActivityRecorder activityRecorder;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String WBS_TASK_CREATE = "WBS_TASK_CREATE";
	private static final String PROJECT_CALENDAR_TASK_CREATE = "PROJECT_CALENDAR_TASK_CREATE";

	@Transactional(readOnly = true)
	public List<WbsTreeNode> findTree(final Long userId, final Long projectId) {
		accessPolicy.getReadableProject(userId, projectId);
		return treeReader.read(projectId);
	}

	/** 같은 부모의 맨 뒤에 붙인다. 출처는 MANUAL, 상태는 TODO. */
	@Transactional
	public WbsTaskChange create(final AuditActor actor, final Long projectId, final CreateWbsTaskCommand command) {
		return create(actor, projectId, command, false);
	}

	/**
	 * 같은 requestId 재전송에는 최초 등록 응답을 돌려주고 업무를 다시 만들지 않는다. 같은 requestId에 다른 입력이면 409.
	 */
	@Transactional
	public WbsTaskChange createIdempotent(final AuditActor actor, final Long projectId, final UUID requestId,
		final CreateWbsTaskCommand command) {
		return createIdempotent(actor, projectId, requestId, command, false);
	}

	/** 프로젝트 캘린더에 등록하는 업무(재전송 안전). WBS 비활성 프로젝트에서는 단계 없이 생성한다. */
	@Transactional
	public WbsTaskChange createFromCalendarIdempotent(final AuditActor actor, final Long projectId,
		final UUID requestId, final CreateWbsTaskCommand command) {
		return createIdempotent(actor, projectId, requestId, command, true);
	}

	private WbsTaskChange createIdempotent(final AuditActor actor, final Long projectId, final UUID requestId,
		final CreateWbsTaskCommand command, final boolean fromCalendar) {
		final String hash = requestHash(projectId, command, fromCalendar);
		return idempotentRequests.execute(actor.userId(), fromCalendar ? PROJECT_CALENDAR_TASK_CREATE : WBS_TASK_CREATE,
			requestId, hash, WbsTaskChange.class,
			() -> requireCreator(actor, projectId, command, fromCalendar),
			() -> create(actor, projectId, command, fromCalendar));
	}

	/** 업무 생성 권한 확인. 재생 전에도 같은 규칙으로 확인한다(create의 에디터·PM 검사와 같다). */
	private void requireCreator(final AuditActor actor, final Long projectId, final CreateWbsTaskCommand command,
		final boolean fromCalendar) {
		final WbsEditor editor = fromCalendar
			? accessPolicy.getCalendarTaskEditor(actor.userId(), projectId)
			: accessPolicy.getEditor(actor.userId(), projectId, ProjectAction.WBS_EDIT);
		if (!fromCalendar && command.parentTaskId() == null) {
			editor.requirePm();
		}
	}

	/** 최상위 업무를 만들 수 있는 PM 편집 권한인지 확인한다. 액션아이템 전환의 재생 전 확인에 쓴다. */
	public void requireTopLevelCreator(final Long userId, final Long projectId) {
		accessPolicy.getEditor(userId, projectId, ProjectAction.WBS_EDIT).requirePm();
	}

	private static String requestHash(final Long projectId, final CreateWbsTaskCommand command,
		final boolean fromCalendar) {
		final TaskDetails details = command.details();
		final TaskAttributes attributes = command.attributes();
		final String assignees = details.assigneeUserIds().stream().sorted().map(String::valueOf)
			.collect(Collectors.joining(","));
		final String effort = details.estimatedEffort() == null ? null
			: details.estimatedEffort().stripTrailingZeros().toPlainString();
		if (details.estimatedHours() != null) {
			return RequestFingerprint.of(projectId, fromCalendar, command.phaseId(), command.parentTaskId(),
				details.name(), details.description(), assignees, details.startDate(), details.endDate(), effort,
				attributes.taskType(), attributes.priority(), attributes.completionCriteria(),
				"hours", details.estimatedHours().stripTrailingZeros().toPlainString());
		}
		return RequestFingerprint.of(projectId, fromCalendar, command.phaseId(), command.parentTaskId(),
			details.name(), details.description(), assignees, details.startDate(), details.endDate(), effort,
			attributes.taskType(), attributes.priority(), attributes.completionCriteria());
	}

	private WbsTaskChange create(final AuditActor actor, final Long projectId, final CreateWbsTaskCommand command,
		final boolean fromCalendar) {
        riskRecalcQueue.enqueueInputChanged(projectId);
		final WbsEditor editor = fromCalendar
			? accessPolicy.getCalendarTaskEditor(actor.userId(), projectId)
			: accessPolicy.getEditor(actor.userId(), projectId, ProjectAction.WBS_EDIT);
		if (fromCalendar && (command.parentTaskId() != null || command.phaseId() != null)) {
			throw new CustomException(ErrorCode.INVALID_WBS_PHASE);
		}
		final TaskDetails details = command.details();
		WbsTask parent = null;
		final Long phaseId;
		if (command.parentTaskId() == null) {
			if (!fromCalendar) {
				editor.requirePm();
				phaseId = requireTopLevelPhase(projectId, command.phaseId());
			} else {
				phaseId = null;
			}
		} else {
			parent = getTask(projectId, command.parentTaskId());
			editor.requireCanAddSubtaskUnder(parent);
			if (parent.isSubtask()) {
				throw new CustomException(ErrorCode.INVALID_WBS_HIERARCHY);
			}
			if (command.phaseId() != null && !Objects.equals(command.phaseId(), parent.getPhaseId())) {
				throw new CustomException(ErrorCode.INVALID_WBS_PHASE);
			}
			phaseId = parent.getPhaseId();
		}
		editor.requireCanAssignOnCreate(details.assigneeUserIds());
		rules.validateSchedule(editor.project(), details.startDate(), details.endDate());
		rules.validateAssignee(projectId, details.assigneeUserIds());
		if (taskRepository.countByProjectId(projectId) >= MAX_ITEMS_PER_PROJECT) {
			throw new CustomException(ErrorCode.WBS_TASK_LIMIT_EXCEEDED);
		}

		final WbsTask task = parent == null
			? WbsTask.task(projectId, phaseId, taskRepository.findLastTopLevelSortOrder(projectId) + 1, details,
			WbsItemSource.MANUAL, actor.userId())
			: WbsTask.subtask(parent, taskRepository.findLastSortOrderUnder(parent.getId()) + 1, details,
			WbsItemSource.MANUAL, actor.userId());
		task.changeAttributes(command.attributes());
		task.placeOnBoard(boardColumnRepository.findInitialColumnId(projectId));
		taskRepository.saveAndFlush(task);
		historyRecorder.created(actor.userId(), List.of(task));
		notifyAssigned(actor.userId(), task);
		if (parent != null) {
			deriveParentAggregates(actor.userId(), parent);
		}
		activityRecorder.record(projectId);
		return changed(task.getId(), projectId);
	}

	/**
	 * 기본 필드를 보낸 값으로 덮어쓴다. 판정 순서: 404 → 403(담당 여부) → 같은 값이면 그대로 성공 → 409(version)
	 * → 403(담당자 변경은 PM만) → 400(값 규칙). 담당자는 바꿀 때만 검증한다(이미 배정된 사람이 나중에 비활성이 돼도 다른 필드 수정은 가능).
	 */
	@Transactional
	public WbsTaskChange update(
		final AuditActor actor,
		final Long projectId,
		final Long taskId,
		final UpdateWbsTaskCommand command
	) {
        riskRecalcQueue.enqueueInputChanged(projectId);
		final WbsEditor editor = accessPolicy.getEditor(actor.userId(), projectId, ProjectAction.WBS_EDIT);
		final WbsTask task = getTask(projectId, taskId);
		editor.requireCanUpdate(task);
		final TaskDetails requested = command.details();
		// Preserve legacy MD without inventing an original duration on unrelated edits.
		final TaskDetails details = command.keepEffort()
			? new TaskDetails(requested.name(), requested.description(), requested.assigneeUserIds(),
				requested.startDate(), requested.endDate(),
				task.getEstimatedHours() == null ? task.getEstimatedEffort() : null, task.getEstimatedHours())
			: requested;
		final Long requestedPhaseId = resolveUpdatePhase(projectId, task, command.phaseId());
		if (task.hasSameDetails(details) && Objects.equals(task.getPhaseId(), requestedPhaseId)) {
			return changed(taskId, projectId);
		}
		requireVersion(task, command.version());

		if (!Objects.equals(task.getAssigneeUserIds(), details.assigneeUserIds())) {
			editor.requirePm();
			rules.validateAssignee(projectId, details.assigneeUserIds());
		}
		final boolean scheduleChanged = !task.hasSameSchedule(details.startDate(), details.endDate());
		if (scheduleChanged) {
			if (taskRepository.existsByParentTaskId(taskId)) {
				throw new CustomException(ErrorCode.WBS_SCHEDULE_DERIVED);
			}
			rules.validateSchedule(editor.project(), details.startDate(), details.endDate());
		}

		final TaskSnapshot before = TaskSnapshot.of(task);
		task.changeDetails(details);
		if (!Objects.equals(task.getPhaseId(), requestedPhaseId)) {
			task.changePhase(requestedPhaseId);
			taskRepository.findAllByParentTaskId(taskId).forEach(child -> child.changePhase(requestedPhaseId));
		}
		taskRepository.flush();
		historyRecorder.changed(actor.userId(), before, TaskSnapshot.of(task));
		final boolean assigneeChanged = !Objects.equals(before.assigneeUserIds(), task.getAssigneeUserIds().stream().sorted().toList());
		if (assigneeChanged) {
			final List<Long> addedAssignees = task.getAssigneeUserIds().stream()
				.filter(userId -> !before.assigneeUserIds().contains(userId)).sorted().toList();
			notifyAssigned(actor.userId(), task, addedAssignees);
		} else if (scheduleChanged) {
			notifyScheduleChanged(actor.userId(), task);
		}
		if (task.isSubtask()) {
			deriveParentAggregates(actor.userId(), getTask(projectId, task.getParentTaskId()));
		}
		activityRecorder.record(projectId);
		return changed(taskId, projectId);
	}

	/**
	 * 드래그 이동(PM만). 같은 부모 안 순서 변경, 다른 작업 아래로(작업 → 하위작업), 최상위로(하위작업 → 작업) 모두 이 API로 한다.
	 * 하위작업을 가진 작업은 다른 작업 아래로 옮길 수 없다(3단계 금지). 옮긴 뒤 옛 부모·새 부모의 형제 순서를 1부터 다시 매기고
	 * 두 상위 작업의 기간을 다시 산출한다. 형제 순서 변경은 version을 올리지 않는다(WbsTaskRepository#updateSortOrder).
	 */
	@Transactional
	public WbsTaskChange move(
		final AuditActor actor,
		final Long projectId,
		final Long taskId,
		final MoveWbsTaskCommand command
	) {
        riskRecalcQueue.enqueueInputChanged(projectId);
		final WbsEditor editor = accessPolicy.getEditor(actor.userId(), projectId, ProjectAction.WBS_EDIT);
		editor.requirePm();
		final WbsTask task = getTask(projectId, taskId);
		final Long newParentId = command.parentTaskId();
		WbsTask newParent = null;
		if (newParentId != null) {
			newParent = getTask(projectId, newParentId);
			if (newParent.getId().equals(taskId) || newParent.isSubtask() || taskRepository.existsByParentTaskId(taskId)) {
				throw new CustomException(ErrorCode.INVALID_WBS_HIERARCHY);
			}
		}

		final Long oldParentId = task.getParentTaskId();
		final boolean sameParent = Objects.equals(oldParentId, newParentId);
		final List<WbsTask> destination = siblings(projectId, newParentId);
		final int currentIndex = sameParent ? destination.indexOf(task) : -1;
		destination.remove(task);
		if (command.index() > destination.size()) {
			throw new CustomException(ErrorCode.INVALID_WBS_POSITION);
		}
		if (sameParent && currentIndex == command.index()) {
			return changed(taskId, projectId);
		}
		requireVersion(task, command.version());

		destination.add(command.index(), task);
		final TaskSnapshot before = TaskSnapshot.of(task);
		final Long destinationPhaseId = newParent == null ? task.getPhaseId() : newParent.getPhaseId();
		task.moveTo(newParentId, destinationPhaseId, command.index() + 1);
		taskRepository.flush();
		historyRecorder.changed(actor.userId(), before, TaskSnapshot.of(task));
		final List<WbsTask> source = new ArrayList<>();
		if (!sameParent) {
			source.addAll(siblings(projectId, oldParentId));
			if (oldParentId != null) {
				deriveParentAggregates(actor.userId(), getTask(projectId, oldParentId));
			}
			if (newParent != null) {
				deriveParentAggregates(actor.userId(), newParent);
			}
			taskRepository.flush();
		}
		// 엔티티 변경을 모두 내보낸 뒤에 순서만 일괄 갱신한다(일괄 갱신은 영속성 컨텍스트를 비운다).
		renumber(destination);
		renumber(source);
		activityRecorder.record(projectId);
		return changed(taskId, projectId);
	}

	/**
	 * 삭제(PM만, 3.2 공통 규칙 '업무 삭제는 PM만'). 삭제 정책이 정해지지 않아(04. WBS·일정 ERD 3절) 되돌리기 쉬운 쪽으로,
	 * 하위작업·선후행 관계·마일스톤 연결이 하나라도 있으면 409 WBS_TASK_IN_USE로 거부한다(연쇄 삭제 없음). 감사 로그를 남긴다.
	 * 변경 이력(task_histories)은 삭제를 막지 않는다: 이력은 지우지 않고 DELETED 이력을 더해 남긴다(task_id FK 없음, V11).
	 */
	@Transactional
	public WbsTaskChange delete(final AuditActor actor, final Long projectId, final Long taskId) {
        riskRecalcQueue.enqueueInputChanged(projectId);
		final WbsEditor editor = accessPolicy.getEditor(actor.userId(), projectId, ProjectAction.WBS_EDIT);
		editor.requirePm();
		final WbsTask task = getTask(projectId, taskId);
		if (taskRepository.existsByParentTaskId(taskId)
			|| dependencyRepository.existsByPredecessorTaskIdOrSuccessorTaskId(taskId, taskId)
			|| milestoneTaskRepository.existsByTaskId(taskId)
            || worklogTasks.existsByTaskId(taskId)) {
			throw new CustomException(ErrorCode.WBS_TASK_IN_USE);
		}

		final Long parentId = task.getParentTaskId();
		final TaskSnapshot before = TaskSnapshot.of(task);
		taskRepository.delete(task);
		taskRepository.flush();
		historyRecorder.deleted(actor.userId(), before);
		if (parentId != null) {
			deriveParentAggregates(actor.userId(), getTask(projectId, parentId));
		}
		auditLogger.record(actor, AuditAction.WBS_TASK_DELETED, AuditTargetType.WBS_TASK, taskId,
			AuditChanges.create()
				.value("projectId", projectId)
				.value("parentTaskId", parentId)
				.value("name", task.getName()));
		activityRecorder.record(projectId);
		return changed(taskId, projectId);
	}

	private WbsTask getTask(final Long projectId, final Long taskId) {
		return taskRepository.findByIdAndProjectId(taskId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.WBS_TASK_NOT_FOUND));
	}

	private Long requireTopLevelPhase(final Long projectId, final Long phaseId) {
		final long phaseCount = phaseRepository.countByProjectId(projectId);
		if (phaseCount == 0) {
			if (phaseId != null) {
				throw new CustomException(ErrorCode.INVALID_WBS_PHASE);
			}
			return null;
		}
		if (phaseId == null) {
			return phaseRepository.findAllByProjectIdOrderByPhaseOrder(projectId).get(0).getId();
		}
		if (phaseRepository.findByIdAndProjectId(phaseId, projectId).isEmpty()) {
			throw new CustomException(ErrorCode.INVALID_WBS_PHASE);
		}
		return phaseId;
	}

	private Long resolveUpdatePhase(final Long projectId, final WbsTask task, final Long requestedPhaseId) {
		if (task.isSubtask()) {
			if (requestedPhaseId != null && !Objects.equals(requestedPhaseId, task.getPhaseId())) {
				throw new CustomException(ErrorCode.INVALID_WBS_PHASE);
			}
			return task.getPhaseId();
		}
		return requestedPhaseId == null ? task.getPhaseId() : requireTopLevelPhase(projectId, requestedPhaseId);
	}

	private static void requireVersion(final WbsTask task, final long version) {
		if (task.getVersion() != version) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
		}
	}

	/** 같은 부모의 형제 목록(표시 순서). parentTaskId가 null이면 최상위 작업. 수정 가능한 새 목록을 돌려준다. */
	private List<WbsTask> siblings(final Long projectId, final Long parentTaskId) {
		return new ArrayList<>(parentTaskId == null
			? taskRepository.findAllByProjectIdAndParentTaskIdIsNullOrderBySortOrderAscIdAsc(projectId)
			: taskRepository.findAllByParentTaskIdOrderBySortOrderAscIdAsc(parentTaskId));
	}

	/** 상위 작업 기간을 하위작업 기간으로 다시 맞추고, 바뀌었으면 상위 작업에 DATE_CHANGED 이력을 남긴다. */
	private void deriveParentAggregates(final Long actorUserId, final WbsTask parent) {
		final TaskSnapshot before = TaskSnapshot.of(parent);
		final List<WbsTask> subtasks = taskRepository.findAllByParentTaskIdOrderBySortOrderAscIdAsc(parent.getId());
		parent.deriveScheduleFrom(subtasks);
		if (!subtasks.isEmpty()) {
			parent.changeProgress(ProgressCalculator.weightedAverage(subtasks));
		}
		historyRecorder.changed(actorUserId, before, TaskSnapshot.of(parent));
	}

	/** 목록 순서대로 1부터 다시 매긴다. 이미 맞는 항목은 건드리지 않는다. */
	private void renumber(final List<WbsTask> ordered) {
		for (int i = 0; i < ordered.size(); i++) {
			final WbsTask task = ordered.get(i);
			if (task.getSortOrder() != i + 1) {
				taskRepository.updateSortOrder(task.getId(), i + 1);
			}
		}
	}

	private void notifyAssigned(final Long actorUserId, final WbsTask task) {
		notifyAssigned(actorUserId, task, task.getAssigneeUserIds().stream().sorted().toList());
	}

	private void notifyAssigned(final Long actorUserId, final WbsTask task, final List<Long> recipients) {
		for (final Long assigneeUserId : recipients) {
			notificationService.publish(new PublishNotification(
				assigneeUserId,
				actorUserId,
				NotificationType.ASSIGNED,
				task.getProjectId(),
				NotificationTargetType.TASK,
				task.getId(),
				"notification.assigned",
				Map.of("taskName", task.getName())
			));
		}
	}

	/** FR-NTF-01: 담당자의 업무 일정(시작·종료일)이 바뀌면 알린다. 담당자가 없으면 받을 사람이 없고, 바꾼 본인은 제외된다. */
	private void notifyScheduleChanged(final Long actorUserId, final WbsTask task) {
		for (final Long assigneeUserId : task.getAssigneeUserIds().stream().sorted().toList()) {
			notificationService.publish(new PublishNotification(
				assigneeUserId,
				actorUserId,
				NotificationType.WBS_SCHEDULE_CHANGED,
				task.getProjectId(),
				NotificationTargetType.TASK,
				task.getId(),
				"notification.wbsScheduleChanged",
				Map.of("taskName", task.getName())
			));
		}
	}

	private WbsTaskChange changed(final Long taskId, final Long projectId) {
		taskRepository.flush();
		return new WbsTaskChange(taskId, treeReader.read(projectId).stream().map(WbsTaskItem::from).toList());
	}
}
