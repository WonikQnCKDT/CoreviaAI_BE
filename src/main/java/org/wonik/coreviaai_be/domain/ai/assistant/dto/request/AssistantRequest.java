package org.wonik.coreviaai_be.domain.ai.assistant.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * AI 도우미 요청(FR-KB-03, FR-PSN-04 범위). 질문은 500자까지, 현재 노트 ID는 선택이다.
 * 질문 원문이 로그에 남지 않도록 toString을 가린다.
 */
public record AssistantRequest(
	@NotBlank @Size(max = 500) String question,
	@Positive Long currentNoteId
) {

	@Override
	public String toString() {
		return "AssistantRequest[redacted]";
	}
}
