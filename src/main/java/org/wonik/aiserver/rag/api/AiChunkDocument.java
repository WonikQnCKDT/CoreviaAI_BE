package org.wonik.aiserver.rag.api;

/**
 * 검색 색인에 넣을 글 한 건(FR-KB-03, document_chunks). 업무 모듈이 권한·승인 규칙에 맞는 글만 골라 넘긴다.
 * aiserver는 본문을 조각으로 나누고 벡터로 바꿔 같은 (sourceType, sourceId)의 기존 조각을 통째로 바꾼다.
 * 본문이 비어 있으면 넣을 조각이 없으므로 기존 조각만 지운다.
 *
 * @param sourceType      글 종류(source_type)
 * @param sourceId        원본 ID(source_id). KB는 지식 허브 등록 ID
 * @param title           제목. 저장하지 않고, 벡터로 바꿀 때 본문 앞에 붙여 검색 정확도를 높이는 데만 쓴다
 * @param content         본문(Markdown). 이미지·첨부 본문은 업무 모듈이 빼고 넘긴다(FR-KB-03)
 * @param visibilityScope 권한 필터용 범위(visibility_scope, 200자 이하). 최종 권한 확인은 업무 모듈이 다시 한다
 */
public record AiChunkDocument(
	AiChunkSourceType sourceType,
	Long sourceId,
	String title,
	String content,
	String visibilityScope
) {

	/** document_chunks.visibility_scope 컬럼 길이(ERD VARCHAR(200)) */
	public static final int MAX_VISIBILITY_SCOPE_LENGTH = 200;

	public AiChunkDocument {
		if (sourceType == null || sourceId == null) {
			throw new IllegalArgumentException("sourceType과 sourceId는 비어 있을 수 없다");
		}
		if (visibilityScope == null || visibilityScope.isBlank()) {
			throw new IllegalArgumentException("visibilityScope는 비어 있을 수 없다");
		}
		if (visibilityScope.length() > MAX_VISIBILITY_SCOPE_LENGTH) {
			throw new IllegalArgumentException("visibilityScope는 " + MAX_VISIBILITY_SCOPE_LENGTH + "자를 넘을 수 없다");
		}
	}
}

