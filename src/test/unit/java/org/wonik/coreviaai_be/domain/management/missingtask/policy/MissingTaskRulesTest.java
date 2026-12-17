package org.wonik.coreviaai_be.domain.management.missingtask.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus.DONE;
import static org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus.IN_PROGRESS;
import static org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus.TODO;

import java.time.LocalDate;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskReason;
import org.wonik.coreviaai_be.domain.management.risk.policy.OverdueRule;

class MissingTaskRulesTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
	private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 4);
	private static final LocalDate THURSDAY = LocalDate.of(2026, 12, 3);

	@Test
	@DisplayName("마감 경과는 OverdueRule과 같은 날짜에만 OVERDUE다")
	void overdueFollowsOverdueRule() {
		final LocalDate past = LocalDate.of(2026, 12, 8);
		final Optional<?> byRule = OverdueRule.evaluate(1L, 10L, IN_PROGRESS, past, TODAY);

		assertThat(byRule).isPresent();
		assertThat(MissingTaskRules.evaluateTask(1L, 10L, IN_PROGRESS, 7L, past, TODAY, TODAY))
			.contains(MissingTaskReason.OVERDUE);

		assertThat(OverdueRule.evaluate(1L, 10L, IN_PROGRESS, TODAY, TODAY)).isEmpty();
		assertThat(MissingTaskRules.evaluateTask(1L, 10L, IN_PROGRESS, 7L, TODAY, TODAY, TODAY))
			.doesNotContain(MissingTaskReason.OVERDUE);

		assertThat(OverdueRule.evaluate(1L, 10L, DONE, past, TODAY)).isEmpty();
		assertThat(MissingTaskRules.evaluateTask(1L, 10L, DONE, null, past, FRIDAY, TODAY)).isEmpty();
	}

	@Test
	@DisplayName("종료일이 없으면 OverdueRule을 호출하지 않고 담당·기한 미지정만 남긴다")
	void nullEndDateSkipsOverdueRule() {
		assertThat(MissingTaskRules.evaluateTask(1L, 10L, TODO, 7L, null, TODAY, TODAY))
			.containsExactly(MissingTaskReason.MISSING_ASSIGNEE_OR_DUE);
	}

	@Test
	@DisplayName("진행 중이고 마지막 기록이 3영업일 전이면 무기록, 1영업일이면 아니다")
	void staleInProgressUsesWeekdays() {
		assertThat(MissingTaskRules.evaluateTask(1L, 10L, IN_PROGRESS, 7L, TODAY.plusDays(1), FRIDAY, TODAY))
			.contains(MissingTaskReason.STALE_IN_PROGRESS);
		assertThat(MissingTaskRules.evaluateTask(1L, 10L, IN_PROGRESS, 7L, TODAY.plusDays(1), THURSDAY, FRIDAY))
			.doesNotContain(MissingTaskReason.STALE_IN_PROGRESS);
	}

	@Test
	@DisplayName("열린 액션아이템이고 업무가 없을 때만 미등록이다")
	void unregisteredActionItem() {
		assertThat(MissingTaskRules.unregisteredActionItem(ActionItemStatus.OPEN, null)).isTrue();
		assertThat(MissingTaskRules.unregisteredActionItem(ActionItemStatus.OPEN, 3L)).isFalse();
		assertThat(MissingTaskRules.unregisteredActionItem(ActionItemStatus.CONVERTED, null)).isFalse();
	}
}
