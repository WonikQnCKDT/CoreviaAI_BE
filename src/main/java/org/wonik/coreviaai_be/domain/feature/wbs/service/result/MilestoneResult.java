package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.MilestoneDeadline;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;

/**
 * 마일스톤 등록 결과. 멱등 재전송에 최초 응답을 저장하므로 JPA 엔티티를 담지 않는다.
 * dDay·delayed·incompleteTaskCount는 등록 시점 값이다.
 */
public record MilestoneResult(
	Long id,
	String name,
	LocalDate targetDate,
	WbsItemSource source,
	long dDay,
	boolean delayed,
	int linkedTaskCount,
	int incompleteTaskCount,
	List<MilestoneLinkedTask> tasks,
	long version
) {

	public static MilestoneResult from(final MilestoneView view) {
		final Milestone milestone = view.milestone();
		final MilestoneDeadline deadline = view.deadline();
		return new MilestoneResult(milestone.getId(), milestone.getName(), milestone.getTargetDate(),
			milestone.getSource(), deadline.dDay(), deadline.delayed(), deadline.linkedTaskCount(),
			deadline.incompleteTaskCount(), view.tasks(), milestone.getVersion());
	}
}
