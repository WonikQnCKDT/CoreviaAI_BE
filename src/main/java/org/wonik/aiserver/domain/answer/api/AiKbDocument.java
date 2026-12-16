package org.wonik.aiserver.domain.answer.api;

/**
 * AI에게 근거로 건네는 문서 한 건(FR-KB-03). documentId는 업무 모듈이 붙인 번호이며,
 * AI가 어떤 문서를 근거로 썼는지 되돌려 받는 데 쓴다.
 */
public record AiKbDocument(
	Long documentId,
	String title,
	String content
) {
}