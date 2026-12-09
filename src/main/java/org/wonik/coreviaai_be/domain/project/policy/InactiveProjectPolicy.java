package org.wonik.coreviaai_be.domain.project.policy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** FR-PRJ-13 lifecycle dates use elapsed UTC days, independent of the viewer's timezone. */
public final class InactiveProjectPolicy {

	public enum Action { NONE, WARN, ARCHIVE, DELETE }

	private InactiveProjectPolicy() { }

	public static Action action(
		final Instant lastActivityAt,
		final Instant archivedAt,
		final Instant now,
		final int inactiveDays,
		final int graceDays,
		final int archiveRetentionDays
	) {
		if (lastActivityAt == null || now == null || inactiveDays < 1 || graceDays < 0 || archiveRetentionDays < 1) {
			return Action.NONE;
		}
		if (archivedAt != null) {
			return !now.isBefore(archivedAt.plus(archiveRetentionDays, ChronoUnit.DAYS)) ? Action.DELETE : Action.NONE;
		}
		final Instant inactiveSince = lastActivityAt.plus(inactiveDays, ChronoUnit.DAYS);
		if (now.isBefore(inactiveSince)) {
			return Action.NONE;
		}
		return !now.isBefore(inactiveSince.plus(graceDays, ChronoUnit.DAYS)) ? Action.ARCHIVE : Action.WARN;
	}
}
