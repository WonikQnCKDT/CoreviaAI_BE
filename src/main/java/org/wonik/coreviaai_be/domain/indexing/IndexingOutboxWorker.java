package org.wonik.coreviaai_be.domain.indexing;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncService;

import lombok.extern.slf4j.Slf4j;

/**
 * 대기 중인 색인 요청을 처리한다.
 * 지식 허브는 기존 승인 문서 동기화에 맡기고, 노트는 document_chunks 허용 종류에 NOTE가 없어 건너뛴다.
 */
@Component
@Slf4j
public class IndexingOutboxWorker {

	static final int MAX_BATCH = 50;

	private final IndexingOutboxRepository repository;
	private final DocumentChunkIndex chunkIndex;
	private final KnowledgeChunkSyncService kbChunkSyncService;
	private final Clock clock;

	public IndexingOutboxWorker(
		final IndexingOutboxRepository repository,
		final DocumentChunkIndex chunkIndex,
		final KnowledgeChunkSyncService kbChunkSyncService,
		final Clock clock
	) {
		this.repository = repository;
		this.chunkIndex = chunkIndex;
		this.kbChunkSyncService = kbChunkSyncService;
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
		final boolean kbReady = chunkIndex.isAvailable();
		boolean syncKnowledge = false;
		for (final IndexingOutboxEntry entry : pending) {
			if (entry.getSourceKind() == IndexingSourceKind.NOTE) {
				entry.markSkipped(now);
				continue;
			}
			if (!kbReady) {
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
