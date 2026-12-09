package org.wonik.global.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 감사 로그(audit_logs)와 로그인 이력(login_history)을 보관 기간(1년, NFR-07)이 지난 행부터 배치로 정리한다.
 * 보관 기간 안의 행은 API로 수정·삭제할 수 없고, 이 서비스가 기간 경과분만 지운다.
 * 테이블 이름은 아래 상수로만 넘기며 사용자 입력은 SQL 문자열에 들어가지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AuditRetentionService {

	public static final int BATCH_SIZE = 1000;
	private static final String AUDIT_LOGS = "audit_logs";
	private static final String LOGIN_HISTORY = "login_history";
	private static final String NOTIFICATIONS = "notifications";

	private final JdbcTemplate jdbc;
	private final Clock clock;

	@Transactional
	public int deleteExpiredAuditLogBatch() {
		return deleteExpiredBatch(AUDIT_LOGS);
	}

	@Transactional
	public int deleteExpiredLoginHistoryBatch() {
		return deleteExpiredBatch(LOGIN_HISTORY);
	}

	@Transactional
	public int deleteExpiredNotificationBatch() {
		return deleteExpiredBatch(NOTIFICATIONS, "created_at");
	}

	private int deleteExpiredBatch(final String table) {
		return deleteExpiredBatch(table, "occurred_at");
	}

	private int deleteExpiredBatch(final String table, final String timestampColumn) {
		final Timestamp cutoff = Timestamp.from(clock.instant().atZone(ZoneOffset.UTC).minusYears(1).toInstant());
		return jdbc.update("""
			delete from %1$s where id in (
			    select id from %1$s where %2$s < ?
			    order by %2$s, id limit ?
			)
			""".formatted(table, timestampColumn), cutoff, BATCH_SIZE);
	}
}
