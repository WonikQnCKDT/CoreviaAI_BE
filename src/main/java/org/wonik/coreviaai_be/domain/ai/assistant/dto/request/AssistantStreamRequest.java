package org.wonik.coreviaai_be.domain.ai.assistant.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 챗봇 스트리밍 질문. 질문 원문이 로그에 남지 않도록 toString을 가린다. */
public record AssistantStreamRequest(
	@NotBlank @Size(max = 500) String question,
	@Positive Long currentNoteId,
	@Positive Long currentProjectId
) {

	@Override
	public String toString() {
		return "AssistantStreamRequest[redacted]";
	}
}
