package org.wonik.coreviaai_be.domain.personal.todo.service.result;
import java.time.Instant;
import java.time.LocalDate;
public record TodoItem(Long id, String source, String title, LocalDate dueDate, boolean done, Instant doneAt,
	Long projectId, String taskStatus, String projectName, int urgency, boolean overdue, Long deliverableId) { }
