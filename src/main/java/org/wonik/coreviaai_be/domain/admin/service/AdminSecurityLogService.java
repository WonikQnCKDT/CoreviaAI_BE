package org.wonik.coreviaai_be.domain.admin.service;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.admin.dto.response.AdminSecurityLogResponse;

import lombok.RequiredArgsConstructor;

/** FR-ADM-04 append-only operational event query. */
@Service
@RequiredArgsConstructor
public class AdminSecurityLogService {
	private final JdbcTemplate jdbcTemplate;

	public List<AdminSecurityLogResponse> find(final Instant from, final Instant to, final Long userId, final String type) {
		final String sql = """
			select source, id, occurred_at, user_id, event_type, summary, ip_address from (
			 select 'LOGIN' source, id, occurred_at, user_id, result event_type,
			 case when result = 'FAILURE' then failure_reason else 'SUCCESS' end summary, ip_address from login_history
			 union all
			 select 'AUDIT' source, id, occurred_at, actor_user_id user_id, action event_type, target_type summary, ip_address from audit_logs
			 union all
			 select 'NOTIFICATION' source, id, created_at occurred_at, recipient_user_id user_id,
			 notification_type event_type, channel summary, null ip_address from notifications
			) events where (? is null or occurred_at >= ?) and (? is null or occurred_at < ?)
			and (? is null or user_id = ?) and (? is null or event_type = ?)
			order by occurred_at desc, source, id desc limit 500
			""";
		return jdbcTemplate.query(sql, (rs, row) -> new AdminSecurityLogResponse(
			rs.getString("source"), rs.getLong("id"), rs.getTimestamp("occurred_at").toInstant(),
			(rs.getObject("user_id") == null) ? null : rs.getLong("user_id"), rs.getString("event_type"),
			rs.getString("summary"), rs.getString("ip_address")),
			from, from, to, to, userId, userId, type, type);
	}
}
