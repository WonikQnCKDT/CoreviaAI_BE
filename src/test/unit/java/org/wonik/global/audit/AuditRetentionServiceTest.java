package org.wonik.global.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class AuditRetentionServiceTest {

	@Test
	void expires_notifications_in_bounded_one_year_batches() {
		final JdbcTemplate jdbc = mock(JdbcTemplate.class);
		final Instant now = Instant.parse("2026-12-08T00:00:00Z");
		final AuditRetentionService service = new AuditRetentionService(jdbc, Clock.fixed(now, ZoneOffset.UTC));
		when(jdbc.update(anyString(), any(Object[].class))).thenReturn(12);

		assertThat(service.deleteExpiredNotificationBatch()).isEqualTo(12);

		final org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
		final org.mockito.ArgumentCaptor<Object[]> parameters = org.mockito.ArgumentCaptor.forClass(Object[].class);
		verify(jdbc).update(sql.capture(), parameters.capture());
		assertThat(sql.getValue()).contains("delete from notifications", "created_at < ?", "limit ?");
		assertThat(parameters.getValue()).containsExactly(Timestamp.from(now.atZone(ZoneOffset.UTC).minusYears(1).toInstant()), 1000);
	}
}
