package org.wonik.coreviaai_be.domain.management.missingtask.policy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskReason;
import org.wonik.coreviaai_be.domain.management.risk.policy.OverdueRule;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;

/**
 * 누락 의심 판정(FR-TSK-11). 마감 경과는 {@link OverdueRule} 결과만 쓴다.
 * 종료일이 없으면 OverdueRule에 넘기지 않는다(그 규칙은 null을 받지 않는다).
 */
public final class MissingTaskRules {

	public static final int STALE_WEEKDAYS = 3;

	private MissingTaskRules() {
	}

	public static boolean unregisteredActionItem(final ActionItemStatus status, final Long taskId) {
		return status == ActionItemStatus.OPEN && taskId == null;
	}

	public static List<MissingTaskReason> evaluateTask(
		final Long projectId,
		final Long taskId,
		final WbsTaskStatus status,
		final Long assigneeUserId,
		final LocalDate endDate,
		final LocalDate latestRecordDate,
		final LocalDate today
	) {
		final List<MissingTaskReason> reasons = new ArrayList<>();
		if (status != WbsTaskStatus.DONE && (assigneeUserId == null || endDate == null)) {
			reasons.add(MissingTaskReason.MISSING_ASSIGNEE_OR_DUE);
		}
		if (endDate != null && OverdueRule.evaluate(projectId, taskId, status, endDate, today).isPresent()) {
			reasons.add(MissingTaskReason.OVERDUE);
		}
		if (status == WbsTaskStatus.IN_PROGRESS
			&& BusinessDayGap.elapsedWeekdays(latestRecordDate, today) >= STALE_WEEKDAYS) {
			reasons.add(MissingTaskReason.STALE_IN_PROGRESS);
		}
		return List.copyOf(reasons);
	}
}
