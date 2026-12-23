package org.wonik.coreviaai_be.domain.system.admin.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AdminSecurityLogResponse;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;

import lombok.RequiredArgsConstructor;

/** FR-ADM-04 append-only operational event query. */
@Service
@RequiredArgsConstructor
public class AdminSecurityLogService {
	private final JdbcTemplate jdbcTemplate;

	public CursorPage<AdminSecurityLogResponse> find(
		final Instant from,
		final Instant to,
		final Long userId,
		final String type,
		final String rawCursor,
		final int size
	) {
		if (size < 1 || size > 100 || (from != null && to != null && !from.isBefore(to))) {
			throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
		}
		final AdminSecurityLogCursor cursor = AdminSecurityLogCursor.decode(rawCursor);
		final String cursorFilter = cursor == null ? "" : """
			and (occurred_at < ? or (occurred_at = ? and
				(source > ? or (source = ? and id < ?))))
			""";
		final String sql = """
			select source, id, occurred_at, user_id, event_type, summary, ip_address from (
			 select 'LOGIN' source, id, occurred_at, user_id, result event_type, result summary, ip_address from login_history
			 union all
			 select 'AUDIT' source, id, occurred_at, actor_user_id user_id, action event_type, target_type summary, ip_address from audit_logs
			 union all
			 select 'NOTIFICATION' source, id, created_at occurred_at, recipient_user_id user_id,
			 notification_type event_type, channel summary, null ip_address from notifications
			) events where (cast(? as timestamp with time zone) is null or occurred_at >= cast(? as timestamp with time zone))
			and (cast(? as timestamp with time zone) is null or occurred_at < cast(? as timestamp with time zone))
			and (cast(? as bigint) is null or user_id = cast(? as bigint))
			and (cast(? as varchar) is null or event_type = cast(? as varchar))
			""" + cursorFilter + " order by occurred_at desc, source asc, id desc limit ?";
		final List<Object> parameters = new ArrayList<>(Arrays.asList(
			timestamp(from), timestamp(from), timestamp(to), timestamp(to), userId, userId, type, type));
		if (cursor != null) {
			parameters.add(timestamp(cursor.occurredAt()));
			parameters.add(timestamp(cursor.occurredAt()));
			parameters.add(cursor.source().name());
			parameters.add(cursor.source().name());
			parameters.add(cursor.id());
		}
		parameters.add(size + 1);
		final List<AdminSecurityLogResponse> fetched = jdbcTemplate.query(sql, (rs, row) -> new AdminSecurityLogResponse(
			rs.getString("source"), rs.getLong("id"), rs.getTimestamp("occurred_at").toInstant(),
			(rs.getObject("user_id") == null) ? null : rs.getLong("user_id"), rs.getString("event_type"),
			rs.getString("summary"), rs.getString("ip_address")), parameters.toArray());
		final boolean hasNext = fetched.size() > size;
		final List<AdminSecurityLogResponse> items = hasNext
			? List.copyOf(fetched.subList(0, size))
			: List.copyOf(fetched);
		final String nextCursor = hasNext ? new AdminSecurityLogCursor(
			items.get(items.size() - 1).occurredAt(),
			AdminSecurityLogCursor.Source.valueOf(items.get(items.size() - 1).source()),
			items.get(items.size() - 1).id()).encode() : null;
		return new CursorPage<>(items, nextCursor, hasNext);
	}

	/** PostgreSQL JDBC 드라이버는 Instant를 바로 바인딩하지 못한다(테스트용 H2는 허용해 드러나지 않는다). */
	private static Timestamp timestamp(final Instant instant) {
		return instant == null ? null : Timestamp.from(instant);
	}
}
