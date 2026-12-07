package org.wonik.aiserver.domain.meeting.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class MeetingSummaryResultValidatorTest {

	private final MeetingSummaryResultValidator validator = new MeetingSummaryResultValidator();

	private final AiMeetingSummaryRequest request = new AiMeetingSummaryRequest(
		7L, "주간 회의", LocalDate.of(2026, 11, 26), "회의 메모", List.of(new AiMeetingMember(11L, "김개발")));

	@Test
	@DisplayName("규칙에 맞는 결과는 통과한다")
	void validResultPasses() {
		AiMeetingSummaryResult result = new AiMeetingSummaryResult(
			"요약",
			List.of("결정 A"),
			List.of(new AiMeetingActionItem("API 초안", 11L, LocalDate.of(2026, 12, 4)),
				new AiMeetingActionItem("테스트 계획", null, null)),
			List.of("경고"));

		assertThatCode(() -> validator.validate(request, result)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("결정사항·액션아이템이 없어도 요약만 있으면 통과한다")
	void emptyListsPass() {
		AiMeetingSummaryResult result = new AiMeetingSummaryResult("정리할 내용이 거의 없다", List.of(), List.of(), List.of());

		assertThatCode(() -> validator.validate(request, result)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("글자 수 한도(1000자)는 딱 1000자까지 통과하고 1001자는 거부한다")
	void textLengthBoundary() {
		String ok = "가".repeat(1000);
		String tooLong = "가".repeat(1001);

		assertThatCode(() -> validator.validate(request, new AiMeetingSummaryResult(
			ok, List.of(ok), List.of(new AiMeetingActionItem(ok, null, null)), List.of()))).doesNotThrowAnyException();

		assertRejected(new AiMeetingSummaryResult(tooLong, List.of(), List.of(), List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", List.of(tooLong), List.of(), List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", List.of(),
			List.of(new AiMeetingActionItem(tooLong, null, null)), List.of()));
	}

	@Test
	@DisplayName("개수 한도(100개)는 100개까지 통과하고 101개는 거부한다")
	void countBoundary() {
		assertThatCode(() -> validator.validate(request, new AiMeetingSummaryResult(
			"요약", decisions(100), actionItems(100), List.of()))).doesNotThrowAnyException();

		assertRejected(new AiMeetingSummaryResult("요약", decisions(101), List.of(), List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", List.of(), actionItems(101), List.of()));
	}

	@Test
	@DisplayName("요약이 비었거나 없으면 거부한다")
	void blankSummaryIsRejected() {
		assertRejected(new AiMeetingSummaryResult(null, List.of(), List.of(), List.of()));
		assertRejected(new AiMeetingSummaryResult("   ", List.of(), List.of(), List.of()));
	}

	@Test
	@DisplayName("빈 결정사항·빈 액션아이템·null 항목은 거부한다")
	void blankItemsAreRejected() {
		assertRejected(new AiMeetingSummaryResult("요약", List.of("  "), List.of(), List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", Arrays.asList("결정", null), List.of(), List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", List.of(),
			List.of(new AiMeetingActionItem("  ", null, null)), List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", List.of(), Collections.singletonList(null), List.of()));
	}

	@Test
	@DisplayName("요청한 멤버가 아닌 담당자는 거부한다")
	void assigneeNotInMembersIsRejected() {
		assertRejected(new AiMeetingSummaryResult("요약", List.of(),
			List.of(new AiMeetingActionItem("일", 999L, null)), List.of()));
	}

	@Test
	@DisplayName("목록이 null이거나 요청·결과가 null이면 거부한다")
	void nullPartsAreRejected() {
		assertRejected(new AiMeetingSummaryResult("요약", null, List.of(), List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", List.of(), null, List.of()));
		assertRejected(new AiMeetingSummaryResult("요약", List.of(), List.of(), null));
		assertThatThrownBy(() -> validator.validate(request, null)).isInstanceOf(CustomException.class);
		assertThatThrownBy(() -> validator.validate(null, new AiMeetingSummaryResult("요약", List.of(), List.of(), List.of())))
			.isInstanceOf(CustomException.class);
	}

	@Test
	@DisplayName("오류 메시지에 AI가 쓴 내용이 남지 않는다")
	void errorDoesNotLeakContent() {
		String secret = "SECRET-ORIGINAL-TEXT-123";

		assertThatThrownBy(() -> validator.validate(request, new AiMeetingSummaryResult(
			"요약", List.of(), List.of(new AiMeetingActionItem(secret, 999L, null)), List.of())))
			.isInstanceOfSatisfying(CustomException.class, e -> {
				assertThat(e.getMessage()).doesNotContain(secret);
				assertThat(e.getCause()).isNull();
			});
	}

	private void assertRejected(final AiMeetingSummaryResult result) {
		assertThatThrownBy(() -> validator.validate(request, result))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
	}

	private static List<String> decisions(final int count) {
		List<String> list = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			list.add("결정 " + i);
		}
		return list;
	}

	private static List<AiMeetingActionItem> actionItems(final int count) {
		List<AiMeetingActionItem> list = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			list.add(new AiMeetingActionItem("일 " + i, null, null));
		}
		return list;
	}
}