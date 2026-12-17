package org.wonik.coreviaai_be.domain.personal.todo.dto.response;
import java.time.Instant;
import java.time.LocalDate;
import org.wonik.coreviaai_be.domain.personal.todo.service.result.TodoItem;
public record TodoItemResponse(Long id, String source, String title, LocalDate dueDate, boolean done, Instant doneAt,
	Long projectId, String taskStatus, String projectName, int urgency, boolean overdue, Long deliverableId,
	Integer taskProgress, Long taskVersion, Boolean leafTask, TodoItem.TaskRisk risk) {
	public TodoItemResponse(Long id, String source, String title, LocalDate dueDate, boolean done, Instant doneAt,
		Long projectId, String taskStatus, String projectName, int urgency, boolean overdue, Long deliverableId) {
		this(id, source, title, dueDate, done, doneAt, projectId, taskStatus, projectName, urgency,
			overdue, deliverableId, null, null, null, null);
	}
	public static TodoItemResponse from(final TodoItem item) {
		return new TodoItemResponse(item.id(),item.source(),item.title(),item.dueDate(),item.done(),item.doneAt(),
			item.projectId(),item.taskStatus(),item.projectName(),item.urgency(),item.overdue(),item.deliverableId(),
			item.taskProgress(),item.taskVersion(),item.leafTask(),item.risk());
	}
}
