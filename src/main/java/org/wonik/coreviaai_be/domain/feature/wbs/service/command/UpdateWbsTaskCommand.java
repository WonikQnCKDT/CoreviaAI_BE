package org.wonik.coreviaai_be.domain.feature.wbs.service.command;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;

/**
 * 작업·하위작업 기본 필드 수정. 보낸 값으로 덮어쓴다.
 *
 * @param version 조회 때 받은 값(낙관적 잠금)
 */
public record UpdateWbsTaskCommand(Long phaseId, TaskDetails details, long version, boolean keepEffort) {
	public UpdateWbsTaskCommand(Long phaseId, TaskDetails details, long version) {
		this(phaseId, details, version, false);
	}
}
