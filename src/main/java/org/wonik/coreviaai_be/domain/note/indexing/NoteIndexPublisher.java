package org.wonik.coreviaai_be.domain.note.indexing;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.indexing.IndexingOperation;
import org.wonik.coreviaai_be.domain.indexing.IndexingOutboxEntry;
import org.wonik.coreviaai_be.domain.indexing.IndexingOutboxRepository;
import org.wonik.coreviaai_be.domain.indexing.IndexingSourceKind;
import org.wonik.coreviaai_be.domain.indexing.IndexingStatus;

/**
 * 노트 생성·수정·삭제 때 색인 요청을 대기열에 넣는다.
 * 노트 조각 저장은 document_chunks의 허용 종류에 NOTE가 생긴 뒤에 워커가 처리한다. 지금은 요청만 남긴다.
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
