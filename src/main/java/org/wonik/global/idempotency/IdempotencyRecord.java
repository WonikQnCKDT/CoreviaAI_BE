package org.wonik.global.idempotency;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 생성 요청의 최초 응답. 같은 request_id 재전송에는 이 응답을 그대로 돌려준다. */
@Getter
@Entity
@Table(name = "idempotency_requests")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IdempotencyRecord {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "request_scope", nullable = false, length = 80)
	private String requestScope;

	@Column(name = "request_id", nullable = false, length = 36)
	private String requestId;

	@Column(name = "request_hash", nullable = false, length = 64)
	private String requestHash;

	@Column(name = "response_body", nullable = false, columnDefinition = "TEXT")
	private String responseBody;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	private IdempotencyRecord(final Long userId, final String requestScope, final String requestId,
		final String requestHash, final String responseBody, final Instant createdAt, final Instant expiresAt) {
		this.userId = userId;
		this.requestScope = requestScope;
		this.requestId = requestId;
		this.requestHash = requestHash;
		this.responseBody = responseBody;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	public static IdempotencyRecord create(final Long userId, final String requestScope, final String requestId,
		final String requestHash, final String responseBody, final Instant createdAt, final Instant expiresAt) {
		return new IdempotencyRecord(userId, requestScope, requestId, requestHash, responseBody, createdAt, expiresAt);
	}

	public boolean isExpiredAt(final Instant now) {
		return !expiresAt.isAfter(now);
	}
}
