package org.wonik.coreviaai_be.domain.project.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class InactiveProjectPolicyTest {

	private static final Instant ACTIVITY = Instant.parse("2026-01-01T00:00:00Z");

	@Test
	void does_not_warn_before_ninety_day_threshold_and_warns_at_threshold() {
		assertThat(action(90, 30, null, 89)).isEqualTo(InactiveProjectPolicy.Action.NONE);
		assertThat(action(90, 30, null, 90)).isEqualTo(InactiveProjectPolicy.Action.WARN);
	}

	@Test
	void archives_after_thirty_day_grace_and_deletes_after_365_archived_days() {
		assertThat(action(90, 30, null, 119)).isEqualTo(InactiveProjectPolicy.Action.WARN);
		assertThat(action(90, 30, null, 120)).isEqualTo(InactiveProjectPolicy.Action.ARCHIVE);
		assertThat(actionAt(ACTIVITY.plusSeconds((90L + 30 + 364) * 86400), ACTIVITY.plusSeconds((90L + 30 + 364 + 364) * 86400)))
			.isEqualTo(InactiveProjectPolicy.Action.NONE);
		assertThat(actionAt(ACTIVITY.plusSeconds((90L + 30 + 365) * 86400), ACTIVITY.plusSeconds((90L + 30 + 365 + 365) * 86400)))
			.isEqualTo(InactiveProjectPolicy.Action.DELETE);
	}

	@Test
	void invalid_settings_or_missing_activity_never_trigger_destructive_action() {
		assertThat(InactiveProjectPolicy.action(null, null, ACTIVITY, 90, 30, 365))
			.isEqualTo(InactiveProjectPolicy.Action.NONE);
		assertThat(InactiveProjectPolicy.action(ACTIVITY, null, ACTIVITY.plusSeconds(9000000), 0, 30, 365))
			.isEqualTo(InactiveProjectPolicy.Action.NONE);
	}

	@Test
	void zero_day_grace_archives_immediately_at_the_inactivity_threshold() {
		assertThat(InactiveProjectPolicy.action(ACTIVITY, null, ACTIVITY.plusSeconds(90L * 86400), 90, 0, 365))
			.isEqualTo(InactiveProjectPolicy.Action.ARCHIVE);
	}

	private InactiveProjectPolicy.Action action(int inactive, int grace, Instant archivedAt, long ageDays) {
		return InactiveProjectPolicy.action(ACTIVITY, archivedAt, ACTIVITY.plusSeconds(ageDays * 86400), inactive, grace, 365);
	}

	private InactiveProjectPolicy.Action actionAt(Instant archivedAt, Instant now) {
		return InactiveProjectPolicy.action(ACTIVITY, archivedAt, now, 90, 30, 365);
	}
}
