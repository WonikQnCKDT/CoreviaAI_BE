package org.wonik.global.user.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.global.security.UserSessionTerminator;
import org.wonik.global.user.entity.UserAccountType;
import org.wonik.global.user.entity.UserStatus;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Deactivates expired external accounts and revokes their existing sessions (FR-ADM-11). */
@Component
@RequiredArgsConstructor
@Slf4j
public class ExternalAccountExpiryScheduler {
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
	private final UserRepository userRepository;
	private final UserSessionTerminator sessionTerminator;
	private final Clock clock;
	private final TransactionTemplate transactionTemplate;

	@Scheduled(cron = "${app.external-account-expiry.cron:0 0 0 * * *}", zone = "Asia/Seoul")
	public void deactivateExpiredAccounts() {
		final LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
		final var expiredUserIds = transactionTemplate.execute(status -> {
			final var expired = userRepository.findAllByStatusAndAccountTypeAndExternalExpiresOnBefore(
				UserStatus.ACTIVE, UserAccountType.EXTERNAL, today);
			expired.forEach(user -> user.deactivate());
			return expired.stream().map(user -> user.getId()).toList();
		});
		if (expiredUserIds == null || expiredUserIds.isEmpty()) return;
		expiredUserIds.forEach(sessionTerminator::terminateAllSessions);
		log.info("Expired external accounts deactivated: count={}", expiredUserIds.size());
	}
}
