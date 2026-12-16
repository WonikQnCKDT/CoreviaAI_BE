package org.wonik.coreviaai_be.domain.management.elaboration.dto;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;

import jakarta.validation.constraints.Size;

/** 수락할 칸. null이 아닌 필드만 업무 설명·완료 조건에 반영한다. */
public record AcceptTaskElaborationRequest(
	@Size(max = WbsTask.DESCRIPTION_MAX_LENGTH, message = "작업 설명은 2000자 이하로 입력해 주세요")
	String description,
	@Size(max = WbsTask.COMPLETION_CRITERIA_MAX_LENGTH, message = "완료 조건은 2000자 이하로 입력해 주세요")
	String completionCriteria
) {
}
