package org.wonik.coreviaai_be.domain.feature.note.indexing;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOperation;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOutboxEntry;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOutboxRepository;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingSourceKind;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingStatus;

/**
 * 노트 생성·수정·삭제 때 색인 요청을 대기열에 넣는다.
 * 대기열을 비우는 워커가 {@link NoteIndexingHandler}로 개인 노트를 색인한다.
 */
@Component
public class NoteIndexPublisher {

	private final IndexingOutboxRepository repository;
	private final Clock clock;
	private final boolean enabled;

	public NoteIndexPublisher(
		final IndexingOutboxRepository repository,
		final Clock clock,
		@Value("${app.ai.indexing.enabled:false}") final boolean enabled
	) {
		this.repository = repository;
		this.clock = clock;
		this.enabled = enabled;
	}

	public void enqueueUpsert(final Long noteId) {
		enqueue(noteId, IndexingOperation.UPSERT);
	}

	public void enqueueDelete(final Long noteId) {
		enqueue(noteId, IndexingOperation.DELETE);
	}

	private void enqueue(final Long noteId, final IndexingOperation operation) {
		if (!enabled || noteId == null) {
			return;
		}
		if (repository.existsBySourceKindAndSourceIdAndOperationAndStatus(
			IndexingSourceKind.NOTE, noteId, operation, IndexingStatus.PENDING)) {
			return;
		}
		repository.save(IndexingOutboxEntry.pending(IndexingSourceKind.NOTE, noteId, operation, clock.instant()));
	}
}
