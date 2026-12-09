package org.wonik.coreviaai_be.domain.risk.policy;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.wonik.coreviaai_be.domain.wbs.entity.type.WbsTaskStatus;

/** Counts active IN_PROGRESS and REVIEW leaf tasks per assignee. */
public final class BottleneckWipPolicy {
	private BottleneckWipPolicy() { }

	public record Task(Long id, Long assigneeId, Long parentTaskId, WbsTaskStatus status) { }
	public record Hit(Long assigneeId, long count) { }

	public static List<Hit> evaluate(final List<Task> tasks, final int threshold) {
		if (threshold < 1) throw new IllegalArgumentException("threshold must be positive");
		final var parentsWithChildren = tasks.stream().map(Task::parentTaskId).filter(Objects::nonNull).collect(Collectors.toSet());
		return tasks.stream()
			.filter(t -> t.assigneeId() != null && !parentsWithChildren.contains(t.id()))
			.filter(t -> t.status() == WbsTaskStatus.IN_PROGRESS || t.status() == WbsTaskStatus.REVIEW)
			.collect(Collectors.groupingBy(Task::assigneeId, Collectors.counting())).entrySet().stream()
			.filter(e -> e.getValue() > threshold).map(e -> new Hit(e.getKey(), e.getValue())).toList();
	}
}
