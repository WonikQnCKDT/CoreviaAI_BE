package org.wonik.aiserver.rag;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 의미 검색 색인을 쓰지 않을 때의 기본 구현(app.ai.rag.enabled가 없거나 false).
 * 항상 사용 불가라고 알려서, 업무 모듈이 기존 키워드 검색만 쓰게 한다.
 * 임베딩 모델(bge-m3)과 저장소(document_chunks, pgvector)가 준비되면 설정을 켜서 실제 구현으로 바꾼다.
 * 사용 불가인데도 다른 메서드를 부르면 잘못 부른 것이므로 503(AI_NOT_READY)으로 알린다.
 */
@Component
@ConditionalOnProperty(name = "app.ai.rag.enabled", havingValue = "false", matchIfMissing = true)
public class DisabledDocumentChunkIndex implements DocumentChunkIndex {

	@Override
	public boolean isAvailable() {
		return false;
	}

	@Override
	public void index(final AiChunkDocument document) {
		throw new CustomException(ErrorCode.AI_NOT_READY);
	}

	@Override
	public void remove(final AiChunkSourceType sourceType, final Long sourceId) {
		throw new CustomException(ErrorCode.AI_NOT_READY);
	}

	@Override
	public List<AiChunkHit> search(final String query, final Set<AiChunkSourceType> sourceTypes, final int limit) {
		throw new CustomException(ErrorCode.AI_NOT_READY);
	}

	@Override
	public Map<Long, Instant> indexedSources(final AiChunkSourceType sourceType) {
		throw new CustomException(ErrorCode.AI_NOT_READY);
	}
}
