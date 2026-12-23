package org.wonik.coreviaai_be.domain.system.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminSecurityLogApiIntegrationTest extends AdminApiTestSupport {

	private static final String SECURITY_LOGS = "/api/admin/security-logs";

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void admin_can_filter_append_only_login_audit_and_notification_logs() throws Exception {
		final User user = saveUser("loguser", USER_PASSWORD, SystemRole.USER, null);
		final Instant occurredAt = clock.instant();
		jdbc.update("INSERT INTO login_history (user_id, login_id, result, failure_reason, ip_address, occurred_at) VALUES (?, ?, ?, ?, ?, ?)",
			user.getId(), "loguser", "FAILURE", "INVALID_CREDENTIALS", "192.0.2.20", occurredAt);
		jdbc.update("INSERT INTO audit_logs (actor_user_id, action, target_type, target_id, details, ip_address, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
			user.getId(), "USER_PROFILE_CHANGED", "USER", user.getId(), null, "192.0.2.20", occurredAt.plusSeconds(1));
		jdbc.update("INSERT INTO notifications (recipient_user_id, notification_type, message_key, channel, created_at) VALUES (?, ?, ?, ?, ?)",
			user.getId(), "PROJECT_INACTIVE", "notification.project.inactive.warning", "IN_APP", occurredAt.plusSeconds(2));

		final JsonNode all = readResponse(getAs(adminCookie, SECURITY_LOGS + "?userId=" + user.getId()));
		assertThat(all.get("items").valueStream().map(row -> row.get("source").asString()).toList())
			.containsExactlyInAnyOrder("LOGIN", "AUDIT", "NOTIFICATION");
		assertThat(all.toString()).doesNotContain("messageParams", "INVALID_CREDENTIALS");
		assertThat(all.get("hasNext").asBoolean()).isFalse();
		assertThat(all.get("nextCursor").isNull()).isTrue();

		final JsonNode failures = readResponse(getAs(adminCookie, SECURITY_LOGS + "?userId=" + user.getId() + "&type=FAILURE"));
		assertThat(failures.get("items").size()).isEqualTo(1);
		assertThat(failures.get("items").get(0).get("source").asString()).isEqualTo("LOGIN");
	}

	@Test
	void admin_can_walk_all_pages_without_gaps_when_timestamps_match() throws Exception {
		final User user = saveUser("cursoruser", USER_PASSWORD, SystemRole.USER, null);
		final Instant occurredAt = clock.instant();
		jdbc.update("INSERT INTO login_history (user_id, login_id, result, failure_reason, ip_address, occurred_at) VALUES (?, ?, ?, ?, ?, ?)",
			user.getId(), "cursoruser", "SUCCESS", null, "192.0.2.21", occurredAt);
		jdbc.update("INSERT INTO audit_logs (actor_user_id, action, target_type, target_id, details, ip_address, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
			user.getId(), "USER_PROFILE_CHANGED", "USER", user.getId(), null, "192.0.2.21", occurredAt);
		jdbc.update("INSERT INTO notifications (recipient_user_id, notification_type, message_key, channel, created_at) VALUES (?, ?, ?, ?, ?)",
			user.getId(), "PROJECT_INACTIVE", "notification.project.inactive.warning", "IN_APP", occurredAt);

		final String filter = "?userId=" + user.getId() + "&size=2";
		final JsonNode first = readResponse(getAs(adminCookie, SECURITY_LOGS + filter));
		assertThat(first.get("items").size()).isEqualTo(2);
		assertThat(first.get("hasNext").asBoolean()).isTrue();
		final String cursor = first.get("nextCursor").asString();
		final JsonNode second = readResponse(getAs(adminCookie, SECURITY_LOGS + filter + "&cursor=" + cursor));
		assertThat(second.get("items").size()).isEqualTo(1);
		assertThat(second.get("hasNext").asBoolean()).isFalse();
		assertThat(second.get("nextCursor").isNull()).isTrue();
		assertThat(first.get("items").valueStream().map(row -> row.get("source").asString()).toList())
			.doesNotContainAnyElementsOf(second.get("items").valueStream().map(row -> row.get("source").asString()).toList());
	}

	@Test
	void admin_can_filter_by_period_with_exclusive_upper_bound() throws Exception {
		final User user = saveUser("perioduser", USER_PASSWORD, SystemRole.USER, null);
		final Instant occurredAt = Instant.parse("2026-11-10T00:00:00Z");
		for (int day = 0; day < 3; day++) {
			jdbc.update("INSERT INTO login_history (user_id, login_id, result, failure_reason, ip_address, occurred_at) VALUES (?, ?, ?, ?, ?, ?)",
				user.getId(), "perioduser", "SUCCESS", null, "192.0.2.22", occurredAt.plusSeconds(86_400L * day));
		}

		final JsonNode page = readResponse(getAs(adminCookie, SECURITY_LOGS + "?userId=" + user.getId()
			+ "&from=2026-11-10T00:00:00Z&to=2026-11-12T00:00:00Z"));

		assertThat(page.get("items").valueStream().map(row -> row.get("occurredAt").asString()).toList())
			.containsExactly("2026-11-11T00:00:00Z", "2026-11-10T00:00:00Z");
	}

	@Test
	void invalid_cursor_is_rejected_and_non_admin_still_cannot_query_logs() throws Exception {
		expectError(getAs(adminCookie, SECURITY_LOGS + "?cursor=not-a-cursor"),
			org.wonik.global.common.exception.ErrorCode.INVALID_CURSOR);
		final User user = saveUser("loguser", USER_PASSWORD, SystemRole.USER, null);
		final Cookie cookie = loginOk(user.getLoginId(), USER_PASSWORD);
		expectError(getAs(cookie, SECURITY_LOGS), org.wonik.global.common.exception.ErrorCode.NOT_FOUND);
	}

}
