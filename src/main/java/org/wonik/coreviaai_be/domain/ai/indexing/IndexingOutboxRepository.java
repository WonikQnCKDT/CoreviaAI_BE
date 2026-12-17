package org.wonik.coreviaai_be.domain.ai.indexing;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndexingOutboxRepository extends JpaRepository<IndexingOutboxEntry, Long> {

	boolean existsBySourceKindAndSourceIdAndOperationAndStatus(
		IndexingSourceKind sourceKind,
		Long sourceId,
		IndexingOperation operation,
		IndexingStatus status
	);

	List<IndexingOutboxEntry> findByStatusOrderByIdAsc(IndexingStatus status, Pageable pageable);
}
