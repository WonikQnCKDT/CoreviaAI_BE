package org.wonik.coreviaai_be.domain.feature.issue.dto.request;

import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueSeverity;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueType;

import jakarta.validation.constraints.NotNull;

public record SaveIssueRequest(
	@NotNull IssueType issueType,
	@NotNull IssueSeverity severity,
	@NotNull String title,
	String description,
	String reproduceSteps,
	String environment,
	Long assigneeUserId,
	LocalDate dueDate,
	Long relatedTaskId,
	Long phaseId,
	Long version
) {
}
