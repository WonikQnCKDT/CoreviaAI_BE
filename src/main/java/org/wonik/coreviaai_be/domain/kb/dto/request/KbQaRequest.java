package org.wonik.coreviaai_be.domain.kb.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 지식 허브 질문 응답 요청(FR-KB-03). 질문 글자 수는 500자까지다.
 * 질문에 민감한 내용이 들어 있을 수 있어 로그에 남지 않도록 toString을 가린다.
 */
public record KbQaRequest(
	@NotBlank @Size(max = 500) String question
) {

	@Override
	public String toString() {
		return "KbQaRequest[redacted]";
	}
}