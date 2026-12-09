package org.wonik.coreviaai_be.domain.missingtask.dto;

import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.missingtask.entity.MissingTaskFinding;
import org.wonik.coreviaai_be.domain.missingtask.entity.MissingTaskReason;
import org.wonik.coreviaai_be.domain.missingtask.entity.MissingTaskTargetType;

/** 누락 의심 한 건. reason·targetType·targetId·projectId로 화면이 이동한다. */
public record MissingTaskResponse(
	Long id,
	Long projectId,
	MissingTaskReason reason,
	MissingTaskTargetType targetType,
	Long targetId,
	Long assigneeUserId,
	LocalDate detectedOn
) {

	public static MissingTaskResponse from(final MissingTaskFinding finding) {
		return new MissingTaskResponse(
			finding.getId(),
			finding.getProjectId(),
			finding.getReason(),
			finding.getTargetType(),
			finding.getTargetId(),
			finding.getAssigneeUserId(),
			finding.getDetectedOn()
		);
	}
}
