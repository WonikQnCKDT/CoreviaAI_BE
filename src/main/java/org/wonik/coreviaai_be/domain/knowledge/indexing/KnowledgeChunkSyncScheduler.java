package org.wonik.coreviaai_be.domain.knowledge.indexing;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncService;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncResult;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * KB 의미 검색 색인을 주기적으로 지식 허브와 맞춘다(FR-KB-03). 의미 검색을 켰을 때(app.ai.rag.enabled=true)만 만들어진다.
 * <p>
 * 애플리케이션의 예약 작업(누락 업무·리스크·알림 등)은 스레드 하나를 함께 쓴다. 임베딩은 오래 걸릴 수 있으므로
 * 예약 스레드는 전용 스레드에 일을 넘기고 바로 돌아가, 다른 예약 작업을 늦추지 않는다.
 * 이전 동기화가 끝나지 않았으면 이번 차례는 건너뛰어 두 번 겹쳐 돌지 않게 한다.
 */
@Component
@ConditionalOnProperty(name = "app.ai.rag.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class KnowledgeChunkSyncScheduler {

	private final KnowledgeChunkSyncService syncService;

	private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
		final Thread thread = new Thread(runnable, "kb-chunk-sync");
		thread.setDaemon(true);
		return thread;
	});
	private final AtomicBoolean running = new AtomicBoolean();

	@Scheduled(fixedDelayString = "${app.ai.rag.kb-sync-interval:PT5M}", initialDelayString = "PT1M")
	public void trigger() {
		if (!running.compareAndSet(false, true)) {
			return;
		}
		try {
			worker.execute(this::runSync);
		} catch (RuntimeException e) {
			running.set(false);
			log.warn("KB 색인 동기화를 시작하지 못했습니다. reason={}", e.getClass().getSimpleName());
		}
	}

	private void runSync() {
		try {
			final KnowledgeChunkSyncResult result = syncService.sync();
			if (result.indexed() + result.removed() + result.failed() + result.deferred() > 0) {
				log.info("KB 색인 동기화: indexed={}, removed={}, failed={}, deferred={}",
					result.indexed(), result.removed(), result.failed(), result.deferred());
			}
		} catch (RuntimeException e) {
			log.error("KB 색인 동기화 실패", e);
		} finally {
			running.set(false);
		}
	}

	@PreDestroy
	void shutdown() {
		worker.shutdownNow();
	}
}
