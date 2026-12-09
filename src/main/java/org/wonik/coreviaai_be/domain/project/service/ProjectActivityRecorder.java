package org.wonik.coreviaai_be.domain.project.service;

import java.time.Clock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** Updates the lifecycle activity marker in the same transaction as a project content change. */
@Component
@RequiredArgsConstructor
public class ProjectActivityRecorder {
	private final JdbcTemplate jdbc;
	private final Clock clock;

	@Transactional
	public void record(final Long projectId) {
		final var now = clock.instant();
		jdbc.update("UPDATE projects SET last_activity_at = GREATEST(COALESCE(last_activity_at, ?), ?), inactive_notified_at = NULL WHERE id = ? AND archived_at IS NULL",
			now, now, projectId);
	}
}
