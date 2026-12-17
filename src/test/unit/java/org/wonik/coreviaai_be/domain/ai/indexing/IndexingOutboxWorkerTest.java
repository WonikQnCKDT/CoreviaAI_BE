package org.wonik.coreviaai_be.domain.ai.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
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
	private final IndexingSourceHandler noteHandler = mock(IndexingSourceHandler.class);
	private IndexingOutboxWorker worker;

	@BeforeEach
	void setUp() {
		when(noteHandler.sourceKind()).thenReturn(IndexingSourceKind.NOTE);
		worker = new IndexingOutboxWorker(repository, chunkIndex, kbChunkSyncService, List.of(noteHandler), clock);
	}

	@Test
	@DisplayName("노트는 처리기에 넘기고, 지식 요청은 의미 검색이 켜져 있을 때만 동기화한다")
	void indexesNotesAndSyncsKnowledgeWhenReady() {
		final IndexingOutboxEntry note = IndexingOutboxEntry.pending(
			IndexingSourceKind.NOTE, 3L, IndexingOperation.UPSERT, clock.instant());
		final IndexingOutboxEntry knowledge = IndexingOutboxEntry.pending(
			IndexingSourceKind.KB, 8L, IndexingOperation.UPSERT, clock.instant());
		when(repository.findByStatusOrderByIdAsc(org.mockito.ArgumentMatchers.eq(IndexingStatus.PENDING), org.mockito.ArgumentMatchers.any(Pageable.class)))
			.thenReturn(List.of(note, knowledge));
		when(chunkIndex.isAvailable()).thenReturn(true);

		assertThat(worker.drain()).isEqualTo(2);

		verify(noteHandler).apply(3L, IndexingOperation.UPSERT);
		assertThat(note.getStatus()).isEqualTo(IndexingStatus.DONE);
		assertThat(knowledge.getStatus()).isEqualTo(IndexingStatus.DONE);
		verify(kbChunkSyncService).sync();
	}

	@Test
	@DisplayName("의미 검색이 꺼져 있으면 노트는 대기 상태로 두고 지식 동기화는 건너뛴다")
	void leavesNotesPendingWhenIndexDisabled() {
		final IndexingOutboxEntry note = IndexingOutboxEntry.pending(
			IndexingSourceKind.NOTE, 3L, IndexingOperation.UPSERT, clock.instant());
		final IndexingOutboxEntry knowledge = IndexingOutboxEntry.pending(
			IndexingSourceKind.KB, 8L, IndexingOperation.DELETE, clock.instant());
		when(repository.findByStatusOrderByIdAsc(org.mockito.ArgumentMatchers.eq(IndexingStatus.PENDING), org.mockito.ArgumentMatchers.any(Pageable.class)))
			.thenReturn(List.of(note, knowledge));
		when(chunkIndex.isAvailable()).thenReturn(false);

		worker.drain();

		assertThat(note.getStatus()).isEqualTo(IndexingStatus.PENDING);
		assertThat(knowledge.getStatus()).isEqualTo(IndexingStatus.SKIPPED);
		verify(noteHandler, never()).apply(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any());
		verify(kbChunkSyncService, never()).sync();
	}

	@Test
	@DisplayName("노트 색인이 실패해도 그 행만 실패로 남고 지식 동기화는 계속한다")
	void noteFailureDoesNotStopKnowledgeSync() {
		final IndexingOutboxEntry note = IndexingOutboxEntry.pending(
			IndexingSourceKind.NOTE, 3L, IndexingOperation.UPSERT, clock.instant());
		final IndexingOutboxEntry knowledge = IndexingOutboxEntry.pending(
			IndexingSourceKind.KB, 8L, IndexingOperation.UPSERT, clock.instant());
		when(repository.findByStatusOrderByIdAsc(org.mockito.ArgumentMatchers.eq(IndexingStatus.PENDING), org.mockito.ArgumentMatchers.any(Pageable.class)))
			.thenReturn(List.of(note, knowledge));
		when(chunkIndex.isAvailable()).thenReturn(true);
		doThrow(new IllegalStateException("embed")).when(noteHandler).apply(3L, IndexingOperation.UPSERT);

		worker.drain();

		assertThat(note.getStatus()).isEqualTo(IndexingStatus.FAILED);
		assertThat(knowledge.getStatus()).isEqualTo(IndexingStatus.DONE);
		verify(kbChunkSyncService).sync();
	}
}
