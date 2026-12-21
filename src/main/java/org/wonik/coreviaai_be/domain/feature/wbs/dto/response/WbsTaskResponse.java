package org.wonik.coreviaai_be.domain.feature.wbs.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTaskItem;

/**
 * WBS 트리의 항목 하나. 작업이면 subtasks에 하위작업이(표시 순서대로), 하위작업이면 빈 배열이 온다.
 *
 * @param assignee        담당자. 없으면 null
 * @param scheduleDerived true면 startDate·endDate가 하위작업 기간으로 산출된 값이라 직접 바꿀 수 없다
 * @param taskType        업무 유형 TASK·DEFECT(FR-TSK-01)
 * @param priority        우선순위 HIGH·MEDIUM·LOW(FR-TSK-01)
 * @param status          진행 상태(공통 코드 TASK_STATUS). 이 API로는 바꾸지 않는다
 * @param version         수정·이동 요청에 그대로 보내는 값(낙관적 잠금)
 */
public record WbsTaskResponse(
	Long id,
	Long phaseId,
	Long parentTaskId,
	int sortOrder,
	String name,
	String description,
	AssigneeResponse assignee,
	List<AssigneeResponse> assignees,
	LocalDate startDate,
	LocalDate endDate,
	boolean scheduleDerived,
	BigDecimal estimatedEffort,
	String taskType,
	String priority,
	int progress,
	String status,
	String source,
	long version,
	List<Long> predecessorTaskIds,
	List<WbsTaskResponse> subtasks,
	BigDecimal estimatedHours
) {
	/** 기존 MD 기반 호출부 호환용. */
	public WbsTaskResponse(
		Long id,
		Long phaseId,
		Long parentTaskId,
		int sortOrder,
		String name,
		String description,
		AssigneeResponse assignee,
		List<AssigneeResponse> assignees,
		LocalDate startDate,
		LocalDate endDate,
		boolean scheduleDerived,
		BigDecimal estimatedEffort,
		String taskType,
		String priority,
		int progress,
		String status,
		String source,
		long version,
		List<Long> predecessorTaskIds,
		List<WbsTaskResponse> subtasks
	) {
		this(id, phaseId, parentTaskId, sortOrder, name, description, assignee, assignees, startDate, endDate, scheduleDerived, estimatedEffort, taskType, priority, progress, status, source, version, predecessorTaskIds, subtasks, null);
	}


	public static WbsTaskResponse from(final WbsTaskItem item) {
		final List<AssigneeResponse> assignees = item.assignees().stream()
			.map(a -> new AssigneeResponse(a.id(), a.name())).toList();
		final AssigneeResponse assignee = assignees.isEmpty() ? null : assignees.get(0);
		return new WbsTaskResponse(item.id(), item.phaseId(), item.parentTaskId(), item.sortOrder(), item.name(),
			item.description(), assignee, assignees, item.startDate(), item.endDate(), item.scheduleDerived(),
			item.estimatedEffort(), item.taskType().name(), item.priority().name(), item.progress(),
			item.status().name(), item.source().name(), item.version(), item.predecessorTaskIds(),
			listOf(item.subtasks()), item.estimatedHours());
	}

	public static List<WbsTaskResponse> listOf(final List<WbsTaskItem> items) {
		return items.stream().map(WbsTaskResponse::from).toList();
	}

	/** 담당자 ID·이름. 사용자를 찾지 못하면 name이 null이다. */
	public record AssigneeResponse(Long id, String name) {
	}
}
