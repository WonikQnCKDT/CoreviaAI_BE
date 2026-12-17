package org.wonik.coreviaai_be.domain.feature.issue.dto.request;

import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;

import jakarta.validation.constraints.NotNull;

public record TransitionIssueRequest(
	@NotNull IssueStatus status,
	String comment,
	@NotNull Long version,
	Boolean saveToKnowledgeHub
) {
}
