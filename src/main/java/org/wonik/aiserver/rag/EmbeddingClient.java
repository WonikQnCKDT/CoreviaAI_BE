package org.wonik.aiserver.rag;

import java.util.List;

/**
 * 글을 숫자 목록(벡터)으로 바꾸는 약속(FR-KB-03, document_chunks.embedding).
 * 검색·색인 코드는 이 약속만 알고, 실제로 어디서 바꾸는지(별도 임베딩 서버 또는 애플리케이션 안)는 모른다.
 * 그래야 임베딩 방식이 바뀌어도 검색·색인 코드를 고치지 않고, 테스트에서 가짜로 바꿔 끼울 수 있다.
 */
public interface EmbeddingClient {

	/**
	 * 지금 임베딩을 쓸 수 있는지 알려 준다.
	 * false면 호출한 쪽은 의미 검색을 하지 않고 기존 키워드 검색으로 대신한다.
	 */
	boolean isAvailable();

	/** 벡터 하나의 길이. document_chunks.embedding 차원과 같아야 한다(bge-m3는 1024). */
	int dimension();

	/**
	 * 글 목록을 같은 순서의 벡터 목록으로 바꾼다.
	 *
	 * @param texts 바꿀 글 목록. 비어 있으면 빈 목록을 돌려준다
	 * @return texts와 같은 순서·같은 개수의 벡터. 각 벡터의 길이는 {@link #dimension()}이다
	 * @throws org.wonik.global.common.exception.CustomException
	 *         준비 안 됨·연결 실패 503, 시간 초과 504, 응답 형식 이상(개수·길이가 맞지 않음 포함) 502
	 */
	List<float[]> embed(List<String> texts);
}
