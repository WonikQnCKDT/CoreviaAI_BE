package org.wonik.coreviaai_be.domain.feature.meeting.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.Meeting.ActionItemValue;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class ActionItemConversionTest {

	@Test
	void convertToTaskLinksTaskAndRecordsApproverOnce() {
		final Instant approvedAt = Instant.parse("2026-12-07T01:00:00Z");
		final ActionItem item = actionItem();

		item.convertToTask(55L, 20L, approvedAt);

		assertThat(item.getStatus()).isEqualTo(ActionItemStatus.CONVERTED);
		assertThat(item.getTaskId()).isEqualTo(55L);
		assertThat(item.getApprovedBy()).isEqualTo(20L);
		assertThat(item.getApprovedAt()).isEqualTo(approvedAt);
		assertThat(item.isReplaceable()).isFalse();
	}

	@Test
	void secondConversionIsRejectedAndKeepsTheFirstTask() {
		final ActionItem item = actionItem();
		item.convertToTask(55L, 20L, Instant.parse("2026-12-07T01:00:00Z"));

		final CustomException failure = catchThrowableOfType(CustomException.class,
			() -> item.convertToTask(99L, 20L, Instant.parse("2026-12-07T02:00:00Z")));

		assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.ACTION_ITEM_NOT_CONVERTIBLE);
		assertThat(item.getTaskId()).isEqualTo(55L);
	}

	private static ActionItem actionItem() {
		final Meeting meeting = Meeting.create(10L, "주간 회의", Instant.parse("2026-11-24T01:00:00Z"), "본문", 20L);
		meeting.replaceActionItems(List.of(new ActionItemValue("검토", 21L, LocalDate.of(2026, 11, 30))));
		return meeting.getActionItems().get(0);
	}
}
