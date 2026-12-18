package org.wonik.coreviaai_be.domain.feature.deliverable.dto.request;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableDecision;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 승인 또는 반려. 의견은 선택이며 이력에만 남긴다. */
public record DeliverableDecisionRequest(
	@NotNull(message = "승인 또는 반려를 선택해 주세요")
	DeliverableDecision decision,

	@Size(max = 2000, message = "의견은 2000자 이하로 입력해 주세요")
	String comment
) {
}
