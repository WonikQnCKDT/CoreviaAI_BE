package org.wonik.aiserver.domain.answer.api;

import java.util.List;

/**
 * 질문 응답 결과. 'AI 초안'이므로 사용자가 확인하는 참고용이다(NFR-10).
 * found가 false면 건네준 문서로는 답할 수 없다는 뜻이며, answer는 null이고 usedDocumentIds는 비어 있다.
 * found가 true면 answer가 있고 usedDocumentIds에는 요청에 있던 문서 번호만 1개 이상 들어 있다.
 */
public record AiKbAnswerResult(
	boolean found,
	String answer,
	List<Long> usedDocumentIds
) {
}
