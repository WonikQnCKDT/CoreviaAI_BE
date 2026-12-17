package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.util.List;
import java.util.Map;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;

/**
 * WBS 트리의 항목 하나와 그 하위작업(표시 순서대로).
 *
 * @param assigneeNames 담당자 ID별 이름
 */
public record WbsTreeNode(WbsTask task, Map<Long, String> assigneeNames, List<WbsTreeNode> subtasks, List<Long> predecessorTaskIds) {

	public WbsTreeNode(final WbsTask task, final Map<Long, String> assigneeNames, final List<WbsTreeNode> subtasks) {
		this(task, assigneeNames, subtasks, List.of());
	}

	/** 하위작업이 있어 기간이 하위작업 기간으로 산출된 작업인지. */
	public boolean scheduleDerived() {
		return !subtasks.isEmpty();
	}
}
