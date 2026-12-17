package org.wonik.coreviaai_be.domain.personal.todo.service.result;

import java.time.Instant;
import java.time.LocalDate;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;

public record TodoItem(Long id, String source, String title, LocalDate dueDate, boolean done, Instant doneAt,
	Long projectId, String taskStatus, String projectName, int urgency, boolean overdue, Long deliverableId,
	Integer taskProgress, Long taskVersion, Boolean leafTask, TaskRisk risk) {

	/** 개인/승인 행 또는 기존 내부 호출은 리스크를 갖지 않는다. */
	public TodoItem(Long id, String source, String title, LocalDate dueDate, boolean done, Instant doneAt,
		Long projectId, String taskStatus, String projectName, int urgency, boolean overdue, Long deliverableId) {
		this(id, source, title, dueDate, done, doneAt, projectId, taskStatus, projectName, urgency, overdue,
			deliverableId, null, null, null, null);
	}

	public record TaskRisk(Long snapshotId, LocalDate baseDate, Instant calculatedAt, String ruleVersion,
		DelayJudgment delayJudgment) {
	}
}
