package org.wonik.coreviaai_be.domain.knowledge.indexing;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOperation;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOutboxEntry;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOutboxRepository;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingSourceKind;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingStatus;

/** 지식 허브 승인·공개 해제 때 색인 요청을 대기열에 넣는다. 꺼져 있으면 아무 것도 쓰지 않는다. */
@Component
public class KnowledgeIndexPublisher {

	private final IndexingOutboxRepository repository;
	private final Clock clock;
	private final boolean enabled;

	public KnowledgeIndexPublisher(
		final IndexingOutboxRepository repository,
		final Clock clock,
		@Value("${app.ai.indexing.enabled:false}") final boolean enabled
	) {
		this.repository = repository;
		this.clock = clock;
		this.enabled = enabled;
	}

	public void enqueueUpsert(final Long registrationId) {
		enqueue(registrationId, IndexingOperation.UPSERT);
	}

	public void enqueueDelete(final Long registrationId) {
		enqueue(registrationId, IndexingOperation.DELETE);
	}

	private void enqueue(final Long registrationId, final IndexingOperation operation) {
		if (!enabled || registrationId == null) {
			return;
		}
		if (repository.existsBySourceKindAndSourceIdAndOperationAndStatus(
			IndexingSourceKind.KB, registrationId, operation, IndexingStatus.PENDING)) {
			return;
		}
		repository.save(IndexingOutboxEntry.pending(IndexingSourceKind.KB, registrationId, operation, clock.instant()));
	}
}
