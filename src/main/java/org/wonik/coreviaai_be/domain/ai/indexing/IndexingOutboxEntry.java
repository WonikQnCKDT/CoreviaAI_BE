package org.wonik.coreviaai_be.domain.ai.indexing;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 색인 요청 한 건. 본문은 넣지 않는다. */
@Getter
@Entity
@Table(name = "indexing_outbox")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IndexingOutboxEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "source_kind", nullable = false, updatable = false, length = 30)
	private IndexingSourceKind sourceKind;

	@Column(name = "source_id", nullable = false, updatable = false)
	private Long sourceId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "operation", nullable = false, updatable = false, length = 20)
	private IndexingOperation operation;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "status", nullable = false, length = 20)
	private IndexingStatus status;

	@Column(name = "attempt_count", nullable = false)
	private int attemptCount;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	private IndexingOutboxEntry(
		final IndexingSourceKind sourceKind,
		final Long sourceId,
		final IndexingOperation operation,
		final Instant now
	) {
		this.sourceKind = sourceKind;
		this.sourceId = sourceId;
		this.operation = operation;
		this.status = IndexingStatus.PENDING;
		this.attemptCount = 0;
		this.createdAt = now;
		this.updatedAt = now;
	}

	public static IndexingOutboxEntry pending(
		final IndexingSourceKind sourceKind,
		final Long sourceId,
		final IndexingOperation operation,
		final Instant now
	) {
		return new IndexingOutboxEntry(sourceKind, sourceId, operation, now);
	}

	public void markDone(final Instant now) {
		this.status = IndexingStatus.DONE;
		this.updatedAt = now;
	}

	public void markSkipped(final Instant now) {
		this.status = IndexingStatus.SKIPPED;
		this.updatedAt = now;
	}

	public void markFailed(final Instant now) {
		this.attemptCount++;
		this.status = IndexingStatus.FAILED;
		this.updatedAt = now;
	}
}
