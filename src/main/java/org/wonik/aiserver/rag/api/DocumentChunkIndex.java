package org.wonik.aiserver.rag.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * aiserver가 업무 모듈에 공개하는 의미 검색 색인 계약(FR-KB-03, ERD 09. 지식 document_chunks).
 * <p>
 * 업무 모듈(coreviaai_be)은 이 패키지(api)만 쓰고 aiserver의 구현 패키지는 import하지 않는다.
 * aiserver는 업무 모듈을 import하지 않는다.
 * 어떤 글을 넣고 뺄지(승인·공개 규칙)와 질문자의 조회 권한 확인은 업무 모듈 책임이다.
 * 이 계약은 건네받은 글을 조각으로 나눠 저장하고, 질문과 비슷한 원본을 찾아 줄 뿐이다.
 * <p>
 * 임베딩 모델이나 저장소가 준비되지 않으면(기본값) {@link #isAvailable()}이 false이고,
 * 업무 모듈은 의미 검색 대신 기존 키워드 검색을 쓴다.
 * 실패는 {@code CustomException}으로 알린다: 사용 불가 503 {@code AI_NOT_READY},
 * 시간 초과 504 {@code AI_TIMEOUT}, 형식 오류 502 {@code AI_GENERATION_FAILED}.
 */
public interface DocumentChunkIndex {

	/** 지금 의미 검색 색인을 쓸 수 있는지 알려 준다. false면 다른 메서드를 부르지 않는다. */
	boolean isAvailable();

	/**
	 * 글 한 건을 색인한다. 같은 (sourceType, sourceId)의 기존 조각은 모두 새 조각으로 바꾼다.
	 * 본문이 비어 있으면 기존 조각만 지운다.
	 */
	void index(AiChunkDocument document);

	/** 원본 한 건의 조각을 모두 지운다. 없으면 아무 일도 하지 않는다. */
	void remove(AiChunkSourceType sourceType, Long sourceId);

	/**
	 * 질문과 비슷한 원본을 찾는다. 원본마다 가장 비슷한 조각의 점수만 남기고, 점수가 높은 순서로 돌려준다.
	 *
	 * @param query       질문
	 * @param sourceTypes 찾을 글 종류. 비어 있으면 빈 목록을 돌려준다
	 * @param limit       돌려줄 원본 수의 상한
	 * @return 점수 높은 순서의 원본 목록. 권한 확인 전 후보이므로 업무 모듈이 반드시 다시 거른다
	 */
	List<AiChunkHit> search(String query, Set<AiChunkSourceType> sourceTypes, int limit);

	/**
	 * 지금 색인돼 있는 원본과 마지막 색인 시각(indexed_at)을 돌려준다.
	 * 업무 모듈이 원본의 승인·공개 상태와 비교해 넣을 것·바꿀 것·뺄 것을 정하는 데 쓴다.
	 *
	 * @param sourceType 글 종류
	 * @return 원본 ID → 마지막 색인 시각
	 */
	Map<Long, Instant> indexedSources(AiChunkSourceType sourceType);
}

