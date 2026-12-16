package org.wonik.coreviaai_be.domain.management.risk.policy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;

/** Counts active IN_PROGRESS and REVIEW leaf tasks per assignee. */
public final class BottleneckWipPolicy {
	private BottleneckWipPolicy() { }

	public record Task(Long id, Set<Long> assigneeIds, Long parentTaskId, WbsTaskStatus status) {
		public Task(final Long id, final Long assigneeId, final Long parentTaskId, final WbsTaskStatus status) {
			this(id, assigneeId == null ? Set.of() : Set.of(assigneeId), parentTaskId, status);
		}
		public Task { assigneeIds = assigneeIds == null ? Set.of() : Set.copyOf(assigneeIds); }
	}
	public record Hit(Long assigneeId, long count) { }

	public static List<Hit> evaluate(final List<Task> tasks, final int threshold) {
		if (threshold < 1) throw new IllegalArgumentException("threshold must be positive");
		final var parentsWithChildren = tasks.stream().map(Task::parentTaskId).filter(Objects::nonNull).collect(Collectors.toSet());
		final Map<Long, Long> counts = new HashMap<>();
		for (final Task task : tasks) {
			if (parentsWithChildren.contains(task.id())
				|| task.status() != WbsTaskStatus.IN_PROGRESS && task.status() != WbsTaskStatus.REVIEW) continue;
			for (final Long assigneeId : task.assigneeIds()) counts.merge(assigneeId, 1L, Long::sum);
		}
		return counts.entrySet().stream()
			.filter(e -> e.getValue() > threshold).map(e -> new Hit(e.getKey(), e.getValue())).toList();
	}
}
