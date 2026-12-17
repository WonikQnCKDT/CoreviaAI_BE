package org.wonik.coreviaai_be.domain.ai.assistant.lock;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Redis 기반 챗봇 세션 동시 요청 방지. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.ai.chat.lock-store",
        havingValue = "redis",
        matchIfMissing = true
)
public class RedisChatRequestLock implements ChatRequestLock {

    private static final String KEY_PREFIX = "chat:lock:";

    // 잠금 토큰이 일치하는 경우에만 삭제한다.
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT =
            new DefaultRedisScript<>("""
                    if redis.call('get', KEYS[1]) == ARGV[1] then
                        return redis.call('del', KEYS[1])
                    end
                    return 0
                    """, Long.class);

    private final StringRedisTemplate redisTemplate;

    @Override
    public boolean tryAcquire(
            final Long sessionId,
            final String lockToken,
            final Duration ttl
    ) {
        if (ttl == null || ttl.compareTo(Duration.ofMillis(1)) < 0) {
            throw new IllegalArgumentException("Invalid lock TTL");
        }

        return Boolean.TRUE.equals(
                redisTemplate.opsForValue().setIfAbsent(
                        key(sessionId),
                        requireToken(lockToken),
                        ttl
                )
        );
    }

    @Override
    public boolean isHeldBy(
            final Long sessionId,
            final String lockToken
    ) {
        return requireToken(lockToken).equals(
                redisTemplate.opsForValue().get(key(sessionId))
        );
    }

    @Override
    public boolean release(
            final Long sessionId,
            final String lockToken
    ) {
        final Long result = redisTemplate.execute(
                RELEASE_SCRIPT,
                List.of(key(sessionId)),
                requireToken(lockToken)
        );

        return Long.valueOf(1L).equals(result);
    }

    private String key(final Long sessionId) {
        if (sessionId == null || sessionId <= 0) {
            throw new IllegalArgumentException("Invalid session ID");
        }

        return KEY_PREFIX + sessionId;
    }

    private String requireToken(final String lockToken) {
        if (lockToken == null || lockToken.isBlank()) {
            throw new IllegalArgumentException("Invalid lock token");
        }

        return lockToken;
    }
}