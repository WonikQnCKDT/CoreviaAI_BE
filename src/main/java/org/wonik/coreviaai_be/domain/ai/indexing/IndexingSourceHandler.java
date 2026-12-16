package org.wonik.coreviaai_be.domain.ai.indexing;

/**
 * 대기열 한 건을 그 도메인의 글으로 바꿔 공통 색인에 넣거나 뺀다.
 * 저장소에 조각을 쓰는 일은 {@code DocumentChunkIndex}가 한다.
 */
public interface IndexingSourceHandler {

	IndexingSourceKind sourceKind();

	/**
	 * 원본 한 건을 색인하거나 지운다.
	 * 원본이 없거나 더 이상 색인 대상이 아니면 기존 조각을 지운다.
	 */
	void apply(long sourceId, IndexingOperation operation);
}
