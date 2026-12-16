package org.wonik.coreviaai_be.domain.ai.assistant.action;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 테스트와 Redis 없는 로컬에서 쓰는 승인 대기 저장소. TTL은 주입된 시계로 확인한다. */
@Component
@ConditionalOnProperty(name = "app.ai.chat.pending-action-store", havingValue = "memory")
public class MemoryPendingActionStore implements PendingActionStore {

	private final Clock clock;
	private final ConcurrentHashMap<String, Stored> stored = new ConcurrentHashMap<>();

	public MemoryPendingActionStore(final Clock clock) {
		this.clock = clock;
	}

	@Override
	public void save(final PendingAction action, final Duration ttl) {
		stored.put(action.actionId(), new Stored(action, clock.instant().plus(ttl)));
	}

	@Override
	public Optional<PendingAction> find(final String actionId) {
		final Stored found = stored.get(actionId);
		if (found == null || expired(found)) {
			return Optional.empty();
		}
		return Optional.of(found.action());
	}

	@Override
	public synchronized boolean consume(final String actionId, final Long userId) {
		final Stored found = stored.get(actionId);
		if (found == null || expired(found) || !found.action().userId().equals(userId)) {
			return false;
		}
		return stored.remove(actionId, found);
	}

	private boolean expired(final Stored found) {
		if (clock.instant().isBefore(found.expiresAt())) {
			return false;
		}
		stored.remove(found.action().actionId(), found);
		return true;
	}

	private record Stored(PendingAction action, Instant expiresAt) {
	}
}
