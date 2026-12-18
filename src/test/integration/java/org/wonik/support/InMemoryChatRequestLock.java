package org.wonik.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.ai.assistant.lock.ChatRequestLock;

import lombok.RequiredArgsConstructor;

/** 테스트용 챗봇 잠금 저장소. Redis의 잠금과 TTL 동작을 재현한다. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.ai.chat.lock-store",
        havingValue = "memory"
)
public class InMemoryChatRequestLock implements ChatRequestLock {

    private final Map<Long, StoredLock> locks = new HashMap<>();

    private final Clock clock;

    @Override
    public synchronized boolean tryAcquire(
            final Long sessionId,
            final String lockToken,
            final Duration ttl
    ) {
        validate(sessionId, lockToken);

        if (ttl == null || ttl.compareTo(Duration.ofMillis(1)) < 0) {
            throw new IllegalArgumentException("Invalid lock TTL");
        }

        if (findActiveLock(sessionId) != null) {
            return false;
        }

        locks.put(
                sessionId,
                new StoredLock(
                        lockToken,
                        clock.instant().plus(ttl)
                )
        );

        return true;
    }

    @Override
    public synchronized boolean isHeldBy(
            final Long sessionId,
            final String lockToken
    ) {
        validate(sessionId, lockToken);

        final StoredLock stored = findActiveLock(sessionId);

        return stored != null
                && stored.lockToken().equals(lockToken);
    }

    @Override
    public synchronized boolean release(
            final Long sessionId,
            final String lockToken
    ) {
        if (!isHeldBy(sessionId, lockToken)) {
            return false;
        }

        locks.remove(sessionId);

        return true;
    }

    /** 테스트가 끝나면 저장된 잠금을 초기화한다. */
    public synchronized void clear() {
        locks.clear();
    }

    private StoredLock findActiveLock(final Long sessionId) {
        final StoredLock stored = locks.get(sessionId);

        if (stored == null) {
            return null;
        }

        if (!clock.instant().isBefore(stored.expiresAt())) {
            locks.remove(sessionId);
            return null;
        }

        return stored;
    }

    private void validate(
            final Long sessionId,
            final String lockToken
    ) {
        if (sessionId == null || sessionId <= 0) {
            throw new IllegalArgumentException("Invalid session ID");
        }

        if (lockToken == null || lockToken.isBlank()) {
            throw new IllegalArgumentException("Invalid lock token");
        }
    }

    private record StoredLock(
            String lockToken,
            Instant expiresAt
    ) {
    }
}