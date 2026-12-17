package org.wonik.coreviaai_be.domain.management.elaboration.dto;

import java.util.List;

import org.wonik.coreviaai_be.domain.management.elaboration.entity.TaskElaborationDraft;
import org.wonik.coreviaai_be.domain.management.elaboration.entity.TaskElaborationStatus;

public record TaskElaborationResponse(
	Long id,
	Long projectId,
	Long taskId,
	String goal,
	String deliverable,
	String completionConditions,
	List<String> questions,
	TaskElaborationStatus status
) {

	public static TaskElaborationResponse from(final TaskElaborationDraft draft, final List<String> questions) {
		return new TaskElaborationResponse(
			draft.getId(),
			draft.getProjectId(),
			draft.getTaskId(),
			draft.getGoal(),
			draft.getDeliverable(),
			draft.getCompletionConditions(),
			questions,
			draft.getStatus()
		);
	}
}
