package org.wonik.coreviaai_be.domain.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncService;

class IndexingOutboxWorkerTest {

	private final Clock clock = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);
	private final IndexingOutboxRepository repository = mock(IndexingOutboxRepository.class);
	private final DocumentChunkIndex chunkIndex = mock(DocumentChunkIndex.class);
	private final KnowledgeChunkSyncService kbChunkSyncService = mock(KnowledgeChunkSyncService.class);
	private final IndexingOutboxWorker worker = new IndexingOutboxWorker(repository, chunkIndex, kbChunkSyncService, clock);

	@Test
	@DisplayName("노트 요청은 건너뛰고, 지식 요청은 의미 검색이 켜져 있을 때만 동기화한다")
	void skipsNotesAndSyncsKnowledgeWhenReady() {
		final IndexingOutboxEntry note = IndexingOutboxEntry.pending(
			IndexingSourceKind.NOTE, 3L, IndexingOperation.UPSERT, clock.instant());
		final IndexingOutboxEntry knowledge = IndexingOutboxEntry.pending(
			IndexingSourceKind.KB, 8L, IndexingOperation.UPSERT, clock.instant());
		when(repository.findByStatusOrderByIdAsc(org.mockito.ArgumentMatchers.eq(IndexingStatus.PENDING), org.mockito.ArgumentMatchers.any(Pageable.class)))
			.thenReturn(List.of(note, knowledge));
		when(chunkIndex.isAvailable()).thenReturn(true);

		assertThat(worker.drain()).isEqualTo(2);

		assertThat(note.getStatus()).isEqualTo(IndexingStatus.SKIPPED);
		assertThat(knowledge.getStatus()).isEqualTo(IndexingStatus.DONE);
		verify(kbChunkSyncService).sync();
	}

	@Test
	@DisplayName("의미 검색이 꺼져 있으면 지식 동기화를 부르지 않고 건너뛴다")
	void skipsKnowledgeWhenIndexDisabled() {
		final IndexingOutboxEntry knowledge = IndexingOutboxEntry.pending(
			IndexingSourceKind.KB, 8L, IndexingOperation.DELETE, clock.instant());
		when(repository.findByStatusOrderByIdAsc(org.mockito.ArgumentMatchers.eq(IndexingStatus.PENDING), org.mockito.ArgumentMatchers.any(Pageable.class)))
			.thenReturn(List.of(knowledge));
		when(chunkIndex.isAvailable()).thenReturn(false);

		worker.drain();

		assertThat(knowledge.getStatus()).isEqualTo(IndexingStatus.SKIPPED);
		verify(kbChunkSyncService, never()).sync();
	}
}
