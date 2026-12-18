package org.wonik.aiserver.domain.answer.api;

import java.util.List;

/**
 * 질문 응답 요청(FR-KB-03). 업무 모듈이 질문자가 볼 수 있는 문서만 골라 넣는다.
 * documents가 비어 있으면 AI를 부를 이유가 없으므로 업무 모듈이 먼저 '관련 문서 없음'으로 끝내야 한다.
 */
public record AiKbAnswerRequest(
	String question,
	List<AiKbDocument> documents
) {
}