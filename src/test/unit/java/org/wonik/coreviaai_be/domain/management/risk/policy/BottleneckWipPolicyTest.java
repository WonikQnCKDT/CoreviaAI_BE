package org.wonik.coreviaai_be.domain.management.risk.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;

class BottleneckWipPolicyTest {
	@Test
	void flags_assignee_only_when_active_wip_exceeds_threshold_and_excludes_unassigned_and_parent_tasks() {
		final List<BottleneckWipPolicy.Task> tasks = List.of(
			new BottleneckWipPolicy.Task(1L, 10L, null, WbsTaskStatus.IN_PROGRESS),
			new BottleneckWipPolicy.Task(2L, 10L, null, WbsTaskStatus.REVIEW),
			new BottleneckWipPolicy.Task(3L, 10L, null, WbsTaskStatus.TODO),
			new BottleneckWipPolicy.Task(4L, 10L, 1L, WbsTaskStatus.IN_PROGRESS),
			new BottleneckWipPolicy.Task(5L, java.util.Set.of(), null, WbsTaskStatus.IN_PROGRESS));
		assertThat(BottleneckWipPolicy.evaluate(tasks, 1)).containsExactly(new BottleneckWipPolicy.Hit(10L, 2));
		assertThat(BottleneckWipPolicy.evaluate(tasks, 2)).isEmpty();
	}

	@Test
	void rejects_non_positive_threshold() {
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
			.isThrownBy(() -> BottleneckWipPolicy.evaluate(List.of(), 0));
	}
}
