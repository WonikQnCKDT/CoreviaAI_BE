package org.wonik.coreviaai_be.domain.knowledge.indexing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncService;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncResult;

class KnowledgeChunkSyncSchedulerTest {

	private final FakeSyncService syncService = new FakeSyncService();
	private final KnowledgeChunkSyncScheduler scheduler = new KnowledgeChunkSyncScheduler(syncService);

	@AfterEach
	void tearDown() {
		syncService.release.countDown();
		scheduler.shutdown();
	}

	@Test
	@DisplayName("동기화는 예약 스레드가 아니라 전용 스레드에서 돈다")
	void runsOnDedicatedThread() throws InterruptedException {
		syncService.release.countDown();

		scheduler.trigger();

		assertThat(eventually(() -> syncService.calls.get() == 1)).isTrue();
		assertThat(syncService.threadNames).containsExactly("kb-chunk-sync");
	}

	@Test
	@DisplayName("이전 동기화가 끝나지 않았으면 이번 차례는 건너뛰고, 끝난 뒤에는 다시 돈다")
	void skipsWhileRunningAndRunsAgainAfterward() throws InterruptedException {
		scheduler.trigger();
		assertThat(syncService.started.await(2, TimeUnit.SECONDS)).isTrue();

		scheduler.trigger();
		syncService.release.countDown();
		Thread.sleep(200);
		assertThat(syncService.calls.get()).isEqualTo(1);

		assertThat(eventually(() -> {
			scheduler.trigger();
			return syncService.calls.get() == 2;
		})).isTrue();
	}

	@Test
	@DisplayName("동기화가 실패해도 다음 차례에 다시 돈다")
	void runsAgainAfterFailure() throws InterruptedException {
		syncService.release.countDown();
		syncService.failFirst = true;

		assertThat(eventually(() -> {
			scheduler.trigger();
			return syncService.calls.get() >= 2;
		})).isTrue();
	}

	/** 최대 2초 동안 조건이 맞을 때까지 기다린다. */
	private static boolean eventually(final BooleanSupplier condition) throws InterruptedException {
		final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
		while (System.nanoTime() < deadline) {
			if (condition.getAsBoolean()) {
				return true;
			}
			Thread.sleep(10);
		}
		return condition.getAsBoolean();
	}

	/** 불린 횟수와 실행 스레드만 기록하는 가짜 동기화. release가 열릴 때까지 끝나지 않는다. */
	private static final class FakeSyncService extends KnowledgeChunkSyncService {

		private final AtomicInteger calls = new AtomicInteger();
		private final List<String> threadNames = new CopyOnWriteArrayList<>();
		private final CountDownLatch started = new CountDownLatch(1);
		private final CountDownLatch release = new CountDownLatch(1);
		private volatile boolean failFirst;

		private FakeSyncService() {
			super(null, null, null, null);
		}

		@Override
		public KnowledgeChunkSyncResult sync() {
			final int call = calls.incrementAndGet();
			threadNames.add(Thread.currentThread().getName());
			started.countDown();
			try {
				release.await(2, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			if (failFirst && call == 1) {
				throw new IllegalStateException("동기화 실패");
			}
			return KnowledgeChunkSyncResult.skipped();
		}
	}
}
