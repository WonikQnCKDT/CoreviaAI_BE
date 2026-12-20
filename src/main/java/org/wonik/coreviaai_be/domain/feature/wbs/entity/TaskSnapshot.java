package org.wonik.coreviaai_be.domain.feature.wbs.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.TaskPriority;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.TaskType;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;

/**
 * 변경 이력을 남기기 위해 바꾸기 전·후에 떠 두는 작업 값. 엔티티는 같은 객체가 바뀌므로 변경 전에 이 값을 먼저 만든다.
 */
public record TaskSnapshot(
	Long taskId,
	Long parentTaskId,
	int sortOrder,
	String name,
	String description,
	List<Long> assigneeUserIds,
	LocalDate startDate,
	LocalDate endDate,
	BigDecimal estimatedEffort,
	TaskType taskType,
	TaskPriority priority,
	String completionCriteria,
	WbsTaskStatus status,
	WbsItemSource source,
	Long boardColumnId,
	int progress,
	BigDecimal estimatedHours
) {
	/** 기존 MD 기반 호출부 호환용. */
	public TaskSnapshot(
		Long taskId,
		Long parentTaskId,
		int sortOrder,
		String name,
		String description,
		List<Long> assigneeUserIds,
		LocalDate startDate,
		LocalDate endDate,
		BigDecimal estimatedEffort,
		TaskType taskType,
		TaskPriority priority,
		String completionCriteria,
		WbsTaskStatus status,
		WbsItemSource source,
		Long boardColumnId,
		int progress
	) {
		this(taskId, parentTaskId, sortOrder, name, description, assigneeUserIds, startDate, endDate, estimatedEffort, taskType, priority, completionCriteria, status, source, boardColumnId, progress, null);
	}


	public static TaskSnapshot of(final WbsTask task) {
		return new TaskSnapshot(task.getId(), task.getParentTaskId(), task.getSortOrder(), task.getName(),
			 task.getDescription(), task.getAssigneeUserIds().stream().sorted().toList(), task.getStartDate(), task.getEndDate(),
			task.getEstimatedEffort(), task.getTaskType(), task.getPriority(), task.getCompletionCriteria(),
			task.getStatus(), task.getSource(), task.getBoardColumnId(), task.getProgress(), task.getEstimatedHours());
	}
}
