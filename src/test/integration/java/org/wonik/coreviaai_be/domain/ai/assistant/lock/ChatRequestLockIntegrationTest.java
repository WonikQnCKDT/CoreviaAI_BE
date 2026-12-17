package org.wonik.coreviaai_be.domain.ai.assistant.lock;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.support.InMemoryChatRequestLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatRequestLockIntegrationTest {

    private static final Long SESSION_ID = 101L;
    private static final String TOKEN_A = "token-a";
    private static final String TOKEN_B = "token-b";
    private static final Duration TTL = Duration.ofSeconds(30);

    private static final Instant NOW =
            Instant.parse("2026-12-14T00:00:00Z");

    private Clock clock;
    private ChatRequestLock lock;

    @BeforeEach
    void setUp() {
        clock = mock(Clock.class);
        when(clock.instant()).thenReturn(NOW);

        lock = new InMemoryChatRequestLock(clock);
    }

    @Test
    @DisplayName("최초 요청은 잠금을 획득한다")
    void acquiresFirstRequest() {
        assertThat(lock.tryAcquire(SESSION_ID, TOKEN_A, TTL))
                .isTrue();

        assertThat(lock.isHeldBy(SESSION_ID, TOKEN_A))
                .isTrue();
    }

    @Test
    @DisplayName("동일 세션의 추가 요청은 잠금을 획득할 수 없다")
    void rejectsSameSession() {
        lock.tryAcquire(SESSION_ID, TOKEN_A, TTL);

        assertThat(lock.tryAcquire(SESSION_ID, TOKEN_B, TTL))
                .isFalse();
    }

    @Test
    @DisplayName("서로 다른 세션은 각각 잠금을 획득할 수 있다")
    void allowsDifferentSessions() {
        assertThat(lock.tryAcquire(101L, TOKEN_A, TTL))
                .isTrue();

        assertThat(lock.tryAcquire(102L, TOKEN_B, TTL))
                .isTrue();
    }

    @Test
    @DisplayName("잠금 해제 후 새로운 요청이 처리될 수 있다")
    void allowsRequestAfterRelease() {
        lock.tryAcquire(SESSION_ID, TOKEN_A, TTL);

        assertThat(lock.release(SESSION_ID, TOKEN_A))
                .isTrue();

        assertThat(lock.tryAcquire(SESSION_ID, TOKEN_B, TTL))
                .isTrue();
    }

    @Test
    @DisplayName("다른 요청이 획득한 잠금을 해제할 수 없다")
    void rejectsWrongToken() {
        lock.tryAcquire(SESSION_ID, TOKEN_A, TTL);

        assertThat(lock.release(SESSION_ID, TOKEN_B))
                .isFalse();

        assertThat(lock.isHeldBy(SESSION_ID, TOKEN_A))
                .isTrue();
    }

    @Test
    @DisplayName("TTL 만료 후 새로운 요청이 잠금을 획득할 수 있다")
    void allowsRequestAfterExpiration() {
        lock.tryAcquire(SESSION_ID, TOKEN_A, TTL);

        when(clock.instant()).thenReturn(NOW.plus(TTL));

        assertThat(lock.isHeldBy(SESSION_ID, TOKEN_A))
                .isFalse();

        assertThat(lock.tryAcquire(SESSION_ID, TOKEN_B, TTL))
                .isTrue();
    }

    @Test
    @DisplayName("만료된 이전 요청이 새로운 잠금을 해제할 수 없다")
    void protectsNewLockAfterExpiration() {
        lock.tryAcquire(SESSION_ID, TOKEN_A, TTL);

        when(clock.instant()).thenReturn(NOW.plusSeconds(31));

        lock.tryAcquire(SESSION_ID, TOKEN_B, TTL);

        assertThat(lock.release(SESSION_ID, TOKEN_A))
                .isFalse();

        assertThat(lock.isHeldBy(SESSION_ID, TOKEN_B))
                .isTrue();
    }

    @Test
    @DisplayName("동시에 들어온 두 요청 중 하나만 잠금을 획득한다")
    void allowsOnlyOneConcurrentRequest() throws Exception {
        final ExecutorService executor =
                Executors.newFixedThreadPool(2);

        final CountDownLatch start = new CountDownLatch(1);

        try {
            final Future<Boolean> first = executor.submit(() -> {
                start.await();
                return lock.tryAcquire(SESSION_ID, TOKEN_A, TTL);
            });

            final Future<Boolean> second = executor.submit(() -> {
                start.await();
                return lock.tryAcquire(SESSION_ID, TOKEN_B, TTL);
            });

            start.countDown();

            final boolean firstAcquired =
                    first.get(5, TimeUnit.SECONDS);

            final boolean secondAcquired =
                    second.get(5, TimeUnit.SECONDS);

            assertThat(firstAcquired ^ secondAcquired)
                    .isTrue();

        } finally {
            executor.shutdownNow();
        }
    }
}