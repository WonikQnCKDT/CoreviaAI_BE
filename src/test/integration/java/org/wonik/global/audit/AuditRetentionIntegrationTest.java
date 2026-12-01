package org.wonik.global.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.support.ApiIntegrationTestSupport;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuditRetentionIntegrationTest extends ApiIntegrationTestSupport {

	private static final Instant NOW = Instant.parse("2028-02-29T12:00:00Z");
	private static final Instant BOUNDARY = Instant.parse("2027-02-28T12:00:00Z");

	@AfterEach
	void cleanUp() {
		jdbcTemplate.update("delete from audit_logs where action = ?", "RETENTION_TEST");
		jdbcTemplate.update("delete from login_history where login_id = ?", "retention-test");
	}

	@Test
	void auditLogsOlderThanOneYearAreDeletedAndBoundaryRowsAreKept() {
		for (Instant time : new Instant[] {BOUNDARY.minusSeconds(1), BOUNDARY, NOW}) {
			jdbcTemplate.update(
				"insert into audit_logs(action, target_type, occurred_at) values (?, ?, ?)",
				"RETENTION_TEST", "USER", Timestamp.from(time));
		}
		var service = new AuditRetentionService(jdbcTemplate, Clock.fixed(NOW, ZoneOffset.UTC));

		assertThat(service.deleteExpiredAuditLogBatch()).isEqualTo(1);
		assertThat(service.deleteExpiredAuditLogBatch()).isZero();
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from audit_logs where action = ?", Integer.class, "RETENTION_TEST")).isEqualTo(2);
	}

	@Test
	void loginHistoryOlderThanOneYearIsDeletedAndBoundaryRowsAreKept() {
		for (Instant time : new Instant[] {BOUNDARY.minusSeconds(1), BOUNDARY, NOW}) {
			jdbcTemplate.update(
				"insert into login_history(login_id, result, ip_address, occurred_at) values (?, ?, ?, ?)",
				"retention-test", "FAILURE", "127.0.0.1", Timestamp.from(time));
		}
		var service = new AuditRetentionService(jdbcTemplate, Clock.fixed(NOW, ZoneOffset.UTC));

		assertThat(service.deleteExpiredLoginHistoryBatch()).isEqualTo(1);
		assertThat(service.deleteExpiredLoginHistoryBatch()).isZero();
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from login_history where login_id = ?", Integer.class, "retention-test")).isEqualTo(2);
	}
}
