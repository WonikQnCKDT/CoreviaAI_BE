package org.wonik.coreviaai_be.domain.feature.meeting.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskReasonCode;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskTargetType;
import org.wonik.coreviaai_be.domain.management.risk.service.result.DetectedRisk;

class MeetingActionItemConversionRulesTest {

	private static final String OVERLOAD = "담당자의 예상 공수가 가용 인일을 초과합니다. 일정이나 담당을 확인해 주세요";

	@Test
	void taskNameKeepsShortContentAndLeavesDescriptionEmpty() {
		final String content = "a".repeat(200);

		assertThat(MeetingService.taskName(content)).isEqualTo(content);
		assertThat(MeetingService.taskDescription(content)).isNull();
	}

	@Test
	void taskNameTruncatesLongContentAndKeepsTheFullTextInDescription() {
		final String content = "a".repeat(201);

		assertThat(MeetingService.taskName(content)).isEqualTo("a".repeat(200));
		assertThat(MeetingService.taskDescription(content)).isEqualTo(content);
	}

	@Test
	void taskNameCountsCodePointsSoSurrogatePairsAreNeverSplit() {
		final String fitsExactly = "a".repeat(199) + "\uD83D\uDE00";
		final String oneOver = "a".repeat(200) + "\uD83D\uDE00";

		assertThat(MeetingService.taskName(fitsExactly)).isEqualTo(fitsExactly);
		assertThat(MeetingService.taskDescription(fitsExactly)).isNull();

		final String truncated = MeetingService.taskName(oneOver);
		assertThat(truncated).isEqualTo("a".repeat(200));
		assertThat(truncated.codePointCount(0, truncated.length())).isEqualTo(200);
		assertThat(MeetingService.taskDescription(oneOver)).isEqualTo(oneOver);
	}

	@Test
	void startDateIsTodayOrDueDateWhicheverIsEarlierWithoutProjectStart() {
		final LocalDate today = LocalDate.of(2026, 12, 7);

		assertThat(MeetingService.startDateFor(today, LocalDate.of(2026, 12, 10), null)).isEqualTo(today);
		assertThat(MeetingService.startDateFor(today, today, null)).isEqualTo(today);
		assertThat(MeetingService.startDateFor(today, LocalDate.of(2026, 12, 1), null))
			.isEqualTo(LocalDate.of(2026, 12, 1));
	}

	@Test
	void startDateNeverPrecedesProjectStart() {
		final LocalDate today = LocalDate.of(2026, 11, 20);
		final LocalDate projectStart = LocalDate.of(2026, 12, 1);

		assertThat(MeetingService.startDateFor(today, LocalDate.of(2026, 12, 10), projectStart)).isEqualTo(projectStart);
		assertThat(MeetingService.startDateFor(today, projectStart, projectStart)).isEqualTo(projectStart);
		assertThat(MeetingService.startDateFor(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 10), projectStart))
			.isEqualTo(LocalDate.of(2026, 12, 5));
	}

	@Test
	void overloadWarningOnlyForTheAssigneeAsUserTarget() {
		final List<DetectedRisk> risks = List.of(
			risk(RiskTargetType.USER, 21L),
			risk(RiskTargetType.USER, 22L),
			risk(RiskTargetType.TASK, 21L));

		assertThat(MeetingService.overloadWarnings(risks, 21L)).containsExactly(OVERLOAD);
		assertThat(MeetingService.overloadWarnings(risks, 23L)).isEmpty();
		assertThat(MeetingService.overloadWarnings(risks, null)).isEmpty();
		assertThat(MeetingService.overloadWarnings(List.of(), 21L)).isEmpty();
	}

	private static DetectedRisk risk(final RiskTargetType targetType, final Long targetId) {
		return new DetectedRisk(1L, RiskReasonCode.OVER_ALLOCATION, targetType, targetId, BigDecimal.valueOf(130), "{}");
	}
}
