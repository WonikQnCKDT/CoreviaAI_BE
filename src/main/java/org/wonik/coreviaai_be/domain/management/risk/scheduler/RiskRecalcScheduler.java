package org.wonik.coreviaai_be.domain.management.risk.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcQueue;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 재계산 워커 구동. 기본은 꺼져 있다(app.risk-recalc.enabled=true일 때만 동작).
 * - 매일 00:01(업무 시간대) 전체 프로젝트를 대기열에 넣는다.
 * - 몇 초마다 대기열을 비운다. 16건씩 배치로 처리하고, 한 틱에 최대 MAX_PER_TICK건까지만 처리한다.
 */
@Component
@ConditionalOnProperty(name = "app.risk-recalc.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class RiskRecalcScheduler {

	/** 한 번에 잠글 배치 크기. 입력 읽기 풀(16)과 맞춘다. */
	private static final int BATCH_SIZE = 16;
	/** 한 틱에서 처리할 최대 항목 수. 틱이 길어지지 않도록 제한한다. */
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
		int total = 0;
		while (total < MAX_PER_TICK) {
			final int claimed = worker.runBatch(BATCH_SIZE);
			if (claimed == 0) {
				return;
			}
			total += claimed;
		}
	}
}
