package org.wonik.coreviaai_be.domain.project.dto.request;

import org.wonik.coreviaai_be.domain.project.entity.type.PhaseGateDecision;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** 게이트 판정 요청(FR-PRJ-05). 반려는 의견이 필수이며 서비스에서 검사한다. */
public record PhaseGateDecisionRequest(
	@NotNull(message = "요청 ID를 확인해 주세요")
	UUID requestId,
	@NotNull(message = "판정을 선택해 주세요")
	PhaseGateDecision decision,

	@Size(max = 1000, message = "의견은 1000자 이하로 입력해 주세요")
	String comment
) {
}
