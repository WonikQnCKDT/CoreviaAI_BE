package org.wonik.coreviaai_be.domain.ai.indexing;

import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 색인 대기열을 주기적으로 비운다. app.ai.indexing.enabled=true일 때만 동작한다.
 * 이전 실행이 끝나지 않았으면 이번 차례는 건너뛴다.
 */
@Component
@ConditionalOnProperty(name = "app.ai.indexing.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class IndexingReconciliationScheduler {

	private final IndexingOutboxWorker worker;
	private final AtomicBoolean running = new AtomicBoolean();

	@Scheduled(fixedDelayString = "${app.ai.indexing.interval:PT1M}", initialDelayString = "PT30S")
	public void trigger() {
		if (!running.compareAndSet(false, true)) {
			return;
		}
		try {
			final int drained = worker.drain();
			if (drained > 0) {
				log.info("색인 대기열 처리: count={}", drained);
			}
		} catch (RuntimeException exception) {
			log.warn("색인 대기열 처리 실패. reason={}", exception.getClass().getSimpleName());
		} finally {
			running.set(false);
		}
	}
}
