package org.wonik.global.idempotency;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 보관 기간이 지난 멱등 응답을 매일 새벽에 지운다. */
@Component
@RequiredArgsConstructor
public class IdempotencyRecordCleanupScheduler {

	private static final Logger log = LoggerFactory.getLogger(IdempotencyRecordCleanupScheduler.class);

	private final IdempotencyRecordRepository repository;
	private final Clock clock;

	@Scheduled(cron = "0 30 3 * * *", zone = "UTC")
	@Transactional
	public void deleteExpired() {
		final int deleted = repository.deleteExpiredAt(clock.instant());
		log.info("Deleted expired idempotency records: {}", deleted);
	}
}
