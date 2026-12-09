package org.wonik.coreviaai_be.domain.admin.controller;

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
		assertThat(all.valueStream().map(row -> row.get("source").asString()).toList())
			.containsExactlyInAnyOrder("LOGIN", "AUDIT", "NOTIFICATION");
		assertThat(all.toString()).doesNotContain("messageParams", "INVALID_CREDENTIALS");

		final JsonNode failures = readResponse(getAs(adminCookie, SECURITY_LOGS + "?userId=" + user.getId() + "&type=FAILURE"));
		assertThat(failures.size()).isEqualTo(1);
		assertThat(failures.get(0).get("source").asString()).isEqualTo("LOGIN");
	}

	@Test
	void non_admin_cannot_query_security_logs() throws Exception {
		final User user = saveUser("loguser", USER_PASSWORD, SystemRole.USER, null);
		final Cookie cookie = loginOk(user.getLoginId(), USER_PASSWORD);
		expectError(getAs(cookie, SECURITY_LOGS), org.wonik.global.common.exception.ErrorCode.NOT_FOUND);
	}
}
