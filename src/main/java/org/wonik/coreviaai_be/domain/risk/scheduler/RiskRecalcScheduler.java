package org.wonik.coreviaai_be.domain.risk.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.risk.recalc.RiskRecalcQueue;
import org.wonik.coreviaai_be.domain.risk.recalc.RiskRecalcWorker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 재계산 워커 구동. 기본은 꺼져 있다(app.risk-recalc.enabled=true일 때만 동작).
 * - 매일 00:01(업무 시간대) 전체 프로젝트를 대기열에 넣는다.
 * - 몇 초마다 대기열을 비운다. 한 번에 최대 MAX_PER_TICK건만 처리해 한 틱이 길어지지 않게 한다.
 */
@Component
@ConditionalOnProperty(name = "app.risk-recalc.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class RiskRecalcScheduler {

	private static final int MAX_PER_TICK = 50;

	private final RiskRecalcQueue queue;
	private final RiskRecalcWorker worker;

	@Scheduled(cron = "${app.risk-recalc.daily-cron:0 1 0 * * *}", zone = "Asia/Seoul")
	public void enqueueDaily() {
		try {
			final int count = queue.enqueueDailyBatch();
			log.info("Daily risk recalc enqueued: projects={}", count);
		} catch (final RuntimeException ex) {
			log.error("Daily risk recalc enqueue failed", ex);
		}
	}

	@Scheduled(fixedDelayString = "${app.risk-recalc.poll-delay-ms:5000}")
	public void drain() {
		for (int i = 0; i < MAX_PER_TICK; i++) {
			if (!worker.runOnce()) {
				return;
			}
		}
	}
}
