package org.wonik.global.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.entity.User;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import tools.jackson.databind.json.JsonMapper;

class IdempotentRequestExecutorTest {

	private static final Long USER_ID = 7L;
	private static final String SCOPE = "TEST_CREATE";
	private static final UUID REQUEST_ID = UUID.fromString("5c1e1f0a-0000-4000-8000-000000000001");
	private static final String HASH = "hash-a";
	private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

	record Result(String value) {
	}

	private IdempotencyRecordRepository repository;
	private EntityManager entityManager;
	private IdempotentRequestExecutor executor;

	@BeforeEach
	void setUp() {
		repository = mock(IdempotencyRecordRepository.class);
		entityManager = mock(EntityManager.class);
		when(entityManager.find(eq(User.class), eq(USER_ID), eq(LockModeType.PESSIMISTIC_WRITE)))
			.thenReturn(mock(User.class));
		executor = new IdempotentRequestExecutor(repository, entityManager, JsonMapper.builder().build(),
			Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	void firstRequestRunsActionAndStoresResponseWithRetention() {
		when(repository.findByUserIdAndRequestScopeAndRequestId(USER_ID, SCOPE, REQUEST_ID.toString()))
			.thenReturn(Optional.empty());

		final Result result = executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> new Result("created"));

		assertThat(result).isEqualTo(new Result("created"));
		final ArgumentCaptor<IdempotencyRecord> saved = ArgumentCaptor.forClass(IdempotencyRecord.class);
		verify(repository).saveAndFlush(saved.capture());
		assertThat(saved.getValue().getRequestScope()).isEqualTo(SCOPE);
		assertThat(saved.getValue().getRequestId()).isEqualTo(REQUEST_ID.toString());
		assertThat(saved.getValue().getRequestHash()).isEqualTo(HASH);
		assertThat(saved.getValue().getResponseBody()).contains("created");
		assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
	}

	@Test
	void replayReturnsStoredResponseWithoutRunningAction() {
		final IdempotencyRecord stored = IdempotencyRecord.create(USER_ID, SCOPE, REQUEST_ID.toString(), HASH,
			"{\"value\":\"original\"}", NOW.minusSeconds(60), NOW.plus(Duration.ofHours(1)));
		when(repository.findByUserIdAndRequestScopeAndRequestId(USER_ID, SCOPE, REQUEST_ID.toString()))
			.thenReturn(Optional.of(stored));
		final AtomicInteger calls = new AtomicInteger();

		final Result result = executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class, IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> {
			calls.incrementAndGet();
			return new Result("should not run");
		});

		assertThat(result).isEqualTo(new Result("original"));
		assertThat(calls).hasValue(0);
		verify(repository, never()).saveAndFlush(any());
	}

	@Test
	void sameRequestIdWithDifferentHashIsRejectedWithoutRunningAction() {
		final IdempotencyRecord stored = IdempotencyRecord.create(USER_ID, SCOPE, REQUEST_ID.toString(), "hash-b",
			"{\"value\":\"original\"}", NOW.minusSeconds(60), NOW.plus(Duration.ofHours(1)));
		when(repository.findByUserIdAndRequestScopeAndRequestId(USER_ID, SCOPE, REQUEST_ID.toString()))
			.thenReturn(Optional.of(stored));
		final AtomicInteger calls = new AtomicInteger();

		assertThatThrownBy(() -> executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class, IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> {
			calls.incrementAndGet();
			return new Result("never");
		})).isInstanceOfSatisfying(CustomException.class,
			ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.REQUEST_ID_CONFLICT));
		assertThat(calls).hasValue(0);
		verify(repository, never()).saveAndFlush(any());
	}

	@Test
	void expiredRecordIsDeletedAndRequestProcessedAgain() {
		final IdempotencyRecord expired = IdempotencyRecord.create(USER_ID, SCOPE, REQUEST_ID.toString(), HASH,
			"{\"value\":\"old\"}", NOW.minus(Duration.ofDays(2)), NOW);
		when(repository.findByUserIdAndRequestScopeAndRequestId(USER_ID, SCOPE, REQUEST_ID.toString()))
			.thenReturn(Optional.of(expired));

		final Result result = executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> new Result("fresh"));

		assertThat(result).isEqualTo(new Result("fresh"));
		verify(repository).delete(expired);
		verify(repository).flush();
		verify(repository).saveAndFlush(any(IdempotencyRecord.class));
	}

	@Test
	void failedActionStoresNothingSoRetryCanSucceed() {
		when(repository.findByUserIdAndRequestScopeAndRequestId(any(), anyString(), anyString()))
			.thenReturn(Optional.empty());

		assertThatThrownBy(() -> executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class, IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> {
			throw new CustomException(ErrorCode.INVALID_WBS_PHASE);
		})).isInstanceOf(CustomException.class);

		verify(repository, never()).saveAndFlush(any());
	}

	@Test
	void unknownUserIsRejectedBeforeAnyLookup() {
		when(entityManager.find(eq(User.class), eq(99L), eq(LockModeType.PESSIMISTIC_WRITE))).thenReturn(null);

		assertThatThrownBy(() -> executor.execute(99L, SCOPE, REQUEST_ID, HASH, Result.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> new Result("never"))).isInstanceOfSatisfying(CustomException.class,
			ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
		verify(repository, never()).findByUserIdAndRequestScopeAndRequestId(any(), any(), any());
	}

	@Test
	void lockTimeoutIsReportedAsConcurrentModificationWithoutRepositoryWork() {
		when(entityManager.find(eq(User.class), eq(USER_ID), eq(LockModeType.PESSIMISTIC_WRITE)))
			.thenThrow(new LockTimeoutException("private database detail"));

		assertThatThrownBy(() -> executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> new Result("never")))
			.isInstanceOfSatisfying(CustomException.class, ex -> {
				assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
				assertThat(ex.getMessage()).doesNotContain("private database detail");
			});
		verifyNoInteractions(repository);
	}

	@Test
	void replayRunsGuardBeforeReturningStoredResponse() {
		final IdempotencyRecord existing = IdempotencyRecord.create(USER_ID, SCOPE, REQUEST_ID.toString(), HASH,
			"{\"value\":\"stored\"}", NOW.minusSeconds(60), NOW.plusSeconds(3600));
		when(repository.findByUserIdAndRequestScopeAndRequestId(USER_ID, SCOPE, REQUEST_ID.toString()))
			.thenReturn(Optional.of(existing));
		final AtomicInteger guardCalls = new AtomicInteger();

		final Result result = executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class,
			guardCalls::incrementAndGet, () -> new Result("never"));

		assertThat(result).isEqualTo(new Result("stored"));
		assertThat(guardCalls).hasValue(1);
	}

	@Test
	void replayIsDeniedWhenGuardRejectsEvenForSameHashOrDifferentHash() {
		final IdempotencyRecord existing = IdempotencyRecord.create(USER_ID, SCOPE, REQUEST_ID.toString(), HASH,
			"{\"value\":\"stored\"}", NOW.minusSeconds(60), NOW.plusSeconds(3600));
		when(repository.findByUserIdAndRequestScopeAndRequestId(USER_ID, SCOPE, REQUEST_ID.toString()))
			.thenReturn(Optional.of(existing));
		final Runnable revoked = () -> {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		};

		for (final String hash : new String[] {HASH, "hash-other"}) {
			assertThatThrownBy(() -> executor.execute(USER_ID, SCOPE, REQUEST_ID, hash, Result.class, revoked,
				() -> new Result("never")))
				.isInstanceOfSatisfying(CustomException.class,
					ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.PROJECT_ACTION_FORBIDDEN));
		}
	}

	@Test
	void guardIsNotRunForFirstRequestBecauseActionChecksPermissionItself() {
		when(repository.findByUserIdAndRequestScopeAndRequestId(USER_ID, SCOPE, REQUEST_ID.toString()))
			.thenReturn(Optional.empty());
		final AtomicInteger guardCalls = new AtomicInteger();

		executor.execute(USER_ID, SCOPE, REQUEST_ID, HASH, Result.class, guardCalls::incrementAndGet,
			() -> new Result("created"));

		assertThat(guardCalls).hasValue(0);
	}
}
