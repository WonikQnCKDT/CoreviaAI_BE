package org.wonik.aiserver.rag.api;

/**
 * 의미 검색 결과 한 건(FR-KB-03). 조각(chunk) 단위가 아니라 원본 문서 단위로, 문서마다 가장 비슷한 조각의 점수만 담는다.
 * 업무 모듈은 sourceId로 원본을 다시 읽으면서 질문자의 조회 권한을 반드시 다시 확인한다(색인에 담긴 범위만 믿지 않는다).
 *
 * @param sourceType 글 종류
 * @param sourceId   원본 ID. KB는 지식 허브 등록 ID
 * @param score      질문과의 코사인 유사도(-1~1). 클수록 비슷하다
 */
public record AiChunkHit(
	AiChunkSourceType sourceType,
	Long sourceId,
	double score
) {
}
