package org.wonik.coreviaai_be.domain.knowledge.service.result;

/**
 * AI 답변의 근거가 되는 문서 한 건. 지금은 지식 허브의 승인 버전만 해당한다(FR-KB-03).
 *
 * @param registrationId  지식 허브 항목 번호. 근거 링크를 만드는 데 쓴다
 * @param versionNo       답변에 쓴 승인 버전 번호. 어느 버전을 보고 답했는지 남기기 위한 값이다
 * @param title           승인 버전 제목
 * @param content         승인 버전 본문. AI에게 보낼 때는 길이를 줄여서 보낸다
 * @param matchedKeywords 질문 핵심 단어 중 이 문서에 걸린 개수. 클수록 질문과 관련이 높다
 */
public record KnowledgeEvidence(
	Long registrationId,
	int versionNo,
	String title,
	String content,
	int matchedKeywords
) {
}
