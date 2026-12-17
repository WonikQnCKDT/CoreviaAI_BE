package org.wonik.coreviaai_be.domain.ai.indexing;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncService;

import lombok.extern.slf4j.Slf4j;

/**
 * 대기 중인 색인 요청을 처리한다.
 * 도메인 처리기가 있는 종류는 그 처리기에 넘긴다. 지식 허브는 승인 문서 동기화에 맡긴다.
 * 색인을 쓸 수 없으면 도메인 처리기 행은 대기 상태로 남겨 다음에 다시 처리한다.
 */
@Component
@Slf4j
public class IndexingOutboxWorker {

	static final int MAX_BATCH = 50;

	private final IndexingOutboxRepository repository;
	private final DocumentChunkIndex chunkIndex;
	private final KnowledgeChunkSyncService kbChunkSyncService;
	private final Map<IndexingSourceKind, IndexingSourceHandler> handlers;
	private final Clock clock;

	public IndexingOutboxWorker(
		final IndexingOutboxRepository repository,
		final DocumentChunkIndex chunkIndex,
		final KnowledgeChunkSyncService kbChunkSyncService,
		final List<IndexingSourceHandler> handlers,
		final Clock clock
	) {
		this.repository = repository;
		this.chunkIndex = chunkIndex;
		this.kbChunkSyncService = kbChunkSyncService;
		this.handlers = new EnumMap<>(IndexingSourceKind.class);
		for (final IndexingSourceHandler handler : handlers) {
			final IndexingSourceHandler previous = this.handlers.put(handler.sourceKind(), handler);
			if (previous != null) {
				throw new IllegalStateException("색인 처리기가 중복입니다. kind=" + handler.sourceKind());
			}
		}
		this.clock = clock;
	}

	@Transactional
	public int drain() {
		final List<IndexingOutboxEntry> pending = repository.findByStatusOrderByIdAsc(
			IndexingStatus.PENDING, PageRequest.of(0, MAX_BATCH));
		if (pending.isEmpty()) {
			return 0;
		}
		final Instant now = clock.instant();
		final boolean indexReady = chunkIndex.isAvailable();
		boolean syncKnowledge = false;
		for (final IndexingOutboxEntry entry : pending) {
			final IndexingSourceHandler handler = handlers.get(entry.getSourceKind());
			if (handler != null) {
				if (!indexReady) {
					continue;
				}
				try {
					handler.apply(entry.getSourceId(), entry.getOperation());
					entry.markDone(now);
				} catch (RuntimeException exception) {
					log.warn("색인 처리 실패. kind={}, reason={}", entry.getSourceKind(), exception.getClass().getSimpleName());
					entry.markFailed(now);
				}
				continue;
			}
			if (!indexReady) {
				entry.markSkipped(now);
				continue;
			}
			syncKnowledge = true;
		}
		if (syncKnowledge) {
			try {
				kbChunkSyncService.sync();
				for (final IndexingOutboxEntry entry : pending) {
					if (entry.getStatus() == IndexingStatus.PENDING) {
						entry.markDone(now);
					}
				}
			} catch (RuntimeException exception) {
				log.warn("지식 색인 동기화 실패. reason={}", exception.getClass().getSimpleName());
				for (final IndexingOutboxEntry entry : pending) {
					if (entry.getStatus() == IndexingStatus.PENDING) {
						entry.markFailed(now);
					}
				}
			}
		}
		return pending.size();
	}
}
