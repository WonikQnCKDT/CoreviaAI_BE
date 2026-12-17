package org.wonik.coreviaai_be.domain.feature.issue.dto.response;

import java.time.Instant;
import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.feature.issue.entity.Issue;

public record IssueResponse(
	Long id,
	Long projectId,
	String issueType,
	String severity,
	String title,
	String description,
	String reproduceSteps,
	String environment,
	String status,
	Long assigneeUserId,
	Long reporterUserId,
	LocalDate dueDate,
	Long relatedTaskId,
	String relatedTaskName,
	Long phaseId,
	String phaseName,
	int reopenCount,
	Instant closedAt,
	long version,
	Instant createdAt,
	Long knowledgeNoteId
) {
	public static IssueResponse of(final Issue issue, final String taskName, final String phaseName, final Long knowledgeNoteId) {
		return new IssueResponse(
			issue.getId(),
			issue.getProjectId(),
			issue.getIssueType().name(),
			issue.getSeverity().name(),
			issue.getTitle(),
			issue.getDescription(),
			issue.getReproduceSteps(),
			issue.getEnvironment(),
			issue.getStatus().name(),
			issue.getAssigneeUserId(),
			issue.getReporterUserId(),
			issue.getDueDate(),
			issue.getRelatedTaskId(),
			taskName,
			issue.getPhaseId(),
			phaseName,
			issue.getReopenCount(),
			issue.getClosedAt(),
			issue.getVersion(),
			issue.getCreatedAt(),
			knowledgeNoteId
		);
	}
}
