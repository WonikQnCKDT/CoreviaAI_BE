package org.wonik.coreviaai_be.domain.knowledge.indexing;

/**
 * KB 의미 검색 색인 동기화 한 번의 결과(FR-KB-03). 로그와 테스트에서 무엇을 했는지 확인하는 데 쓴다.
 *
 * @param ran      색인을 쓸 수 있어 실제로 동기화했는지. false면 나머지 값은 모두 0이다
 * @param indexed  새로 넣거나 새 승인 버전으로 바꾼 문서 수
 * @param removed  공개가 끝나(해제·삭제) 색인에서 뺀 문서 수
 * @param failed   실패한 문서 수. 다음 동기화에서 다시 시도한다
 * @param deferred 한 번에 처리할 수 있는 수를 넘어 다음 동기화로 미룬 문서 수
 */
public record KnowledgeChunkSyncResult(
	boolean ran,
	int indexed,
	int removed,
	int failed,
	int deferred
) {

	/** 색인을 쓸 수 없어 동기화하지 않았다. */
	public static KnowledgeChunkSyncResult skipped() {
		return new KnowledgeChunkSyncResult(false, 0, 0, 0, 0);
	}
}
