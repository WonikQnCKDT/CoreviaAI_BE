package org.wonik.coreviaai_be.domain.project.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

/** 단계 시작·완료 요청. 같은 requestId 재전송은 최초 전이 결과를 돌려준다. */
public record PhaseTransitionRequest(
	@NotNull(message = "요청 ID를 확인해 주세요")
	UUID requestId
) {
}
