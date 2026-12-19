package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.TaskPriority;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.TaskType;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;

/**
 * WBS 트리의 항목 하나를 담은 서비스 결과 값. 멱등 재전송에 최초 응답을 저장하므로 JPA 엔티티를 담지 않는다.
 *
 * @param assignee        담당자. 없으면 null
 * @param scheduleDerived true면 startDate·endDate가 하위작업 기간으로 산출된 값이라 직접 바꿀 수 없다
 * @param subtasks        하위작업(표시 순서대로). 하위작업이면 빈 목록
 */
public record WbsTaskItem(
	Long id,
	Long phaseId,
	Long parentTaskId,
	int sortOrder,
	String name,
	String description,
	Assignee assignee,
	List<Assignee> assignees,
	LocalDate startDate,
	LocalDate endDate,
	boolean scheduleDerived,
	BigDecimal estimatedEffort,
	TaskType taskType,
	TaskPriority priority,
	int progress,
	WbsTaskStatus status,
	WbsItemSource source,
	long version,
	List<Long> predecessorTaskIds,
	List<WbsTaskItem> subtasks,
	BigDecimal estimatedHours
) {
	/** 기존 MD 기반 호출부 호환용. */
	public WbsTaskItem(
		Long id,
		Long phaseId,
		Long parentTaskId,
		int sortOrder,
		String name,
		String description,
		Assignee assignee,
		List<Assignee> assignees,
		LocalDate startDate,
		LocalDate endDate,
		boolean scheduleDerived,
		BigDecimal estimatedEffort,
		TaskType taskType,
		TaskPriority priority,
		int progress,
		WbsTaskStatus status,
		WbsItemSource source,
		long version,
		List<Long> predecessorTaskIds,
		List<WbsTaskItem> subtasks
	) {
		this(id, phaseId, parentTaskId, sortOrder, name, description, assignee, assignees, startDate, endDate, scheduleDerived, estimatedEffort, taskType, priority, progress, status, source, version, predecessorTaskIds, subtasks, null);
	}


	public static WbsTaskItem from(final WbsTreeNode node) {
		final WbsTask task = node.task();
		final List<Assignee> assignees = task.getAssigneeUserIds().stream().sorted()
			.map(id -> new Assignee(id, node.assigneeNames().get(id))).toList();
		final Assignee assignee = assignees.isEmpty() ? null : assignees.get(0);
		return new WbsTaskItem(task.getId(), task.getPhaseId(), task.getParentTaskId(), task.getSortOrder(),
			task.getName(), task.getDescription(), assignee, assignees, task.getStartDate(), task.getEndDate(),
			node.scheduleDerived(), task.getEstimatedEffort(), task.getTaskType(), task.getPriority(),
			task.getProgress(), task.getStatus(), task.getSource(), task.getVersion(), node.predecessorTaskIds(),
			node.subtasks().stream().map(WbsTaskItem::from).toList(), task.getEstimatedHours());
	}

	/** 담당자 ID·이름. 사용자를 찾지 못하면 name이 null이다. */
	public record Assignee(Long id, String name) {
	}
}
