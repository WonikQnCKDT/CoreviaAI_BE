package org.wonik.global.audit;

import java.util.function.IntSupplier;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 실행 한 번에 테이블별 최대 10,000건까지만 정리하고, 배치마다 독립 트랜잭션으로 지운다. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.audit-retention.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class AuditRetentionScheduler {

	private static final int MAX_BATCHES = 10;
	private final AuditRetentionService retention;

	@Scheduled(cron = "${app.audit-retention.cron:0 40 0 * * *}", zone = "UTC")
	public void cleanExpiredLogs() {
		final int auditDeleted = deleteAll(retention::deleteExpiredAuditLogBatch);
		final int loginDeleted = deleteAll(retention::deleteExpiredLoginHistoryBatch);
		final int notificationsDeleted = deleteAll(retention::deleteExpiredNotificationBatch);
		log.info("Audit retention completed: auditLogsDeleted={}, loginHistoryDeleted={}, notificationsDeleted={}", auditDeleted, loginDeleted, notificationsDeleted);
	}

	private int deleteAll(final IntSupplier batch) {
		int deleted = 0;
		for (int i = 0; i < MAX_BATCHES; i++) {
			final int count = batch.getAsInt();
			deleted += count;
			if (count < AuditRetentionService.BATCH_SIZE) {
				break;
			}
		}
		return deleted;
	}
}
