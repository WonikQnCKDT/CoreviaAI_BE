package org.wonik.aiserver.domain.meeting.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;

class MeetingSummaryResultNormalizerTest {

	private final MeetingSummaryResultNormalizer normalizer = new MeetingSummaryResultNormalizer();

	@Test
	@DisplayName("공백을 지우고 빈 결정사항·경고와 똑같은 항목을 버린다")
	void trimsAndDropsBlankAndDuplicateTexts() {
		AiMeetingSummaryResult result = new AiMeetingSummaryResult(
			"  요약  ",
			Arrays.asList(" 결정 A ", "결정 A", "   ", null, "결정 B"),
			List.of(),
			Arrays.asList("경고 1", " 경고 1 ", ""));

		AiMeetingSummaryResult normalized = normalizer.normalize(request(member(11L)), result);

		assertThat(normalized.summary()).isEqualTo("요약");
		assertThat(normalized.decisions()).containsExactly("결정 A", "결정 B");
		assertThat(normalized.warnings()).containsExactly("경고 1");
	}

	@Test
	@DisplayName("내용이 비었거나 똑같은 액션아이템은 하나만 남긴다")
	void dropsBlankAndDuplicateActionItems() {
		LocalDate due = LocalDate.of(2026, 12, 4);
		AiMeetingSummaryResult result = new AiMeetingSummaryResult("요약", List.of(),
			Arrays.asList(
				new AiMeetingActionItem(" API 초안 ", 11L, due),
				new AiMeetingActionItem("API 초안", 11L, due),
				new AiMeetingActionItem("API 초안", 11L, null),
				new AiMeetingActionItem("  ", 11L, due),
				null),
			List.of());

		AiMeetingSummaryResult normalized = normalizer.normalize(request(member(11L)), result);

		assertThat(normalized.actionItems()).containsExactly(
			new AiMeetingActionItem("API 초안", 11L, due),
			new AiMeetingActionItem("API 초안", 11L, null));
	}

	@Test
	@DisplayName("멤버 목록에 없는 담당자는 비우고 경고를 붙인다. 멤버인 담당자는 그대로 둔다")
	void clearsAssigneeNotInMembers() {
		AiMeetingSummaryResult result = new AiMeetingSummaryResult("요약", List.of(),
			List.of(
				new AiMeetingActionItem("일 1", 11L, null),
				new AiMeetingActionItem("일 2", 999L, null),
				new AiMeetingActionItem("일 3", null, null)),
			List.of("원래 경고"));

		AiMeetingSummaryResult normalized = normalizer.normalize(request(member(11L)), result);

		assertThat(normalized.actionItems().get(0).assigneeUserId()).isEqualTo(11L);
		assertThat(normalized.actionItems().get(1).assigneeUserId()).isNull();
		assertThat(normalized.actionItems().get(2).assigneeUserId()).isNull();
		assertThat(normalized.warnings()).hasSize(2);
		assertThat(normalized.warnings().get(0)).isEqualTo("원래 경고");
		assertThat(normalized.warnings().get(1)).contains("1건");
	}

	@Test
	@DisplayName("멤버 목록이 없으면 모든 담당자를 비운다")
	void clearsAllAssigneesWhenNoMembers() {
		AiMeetingSummaryResult result = new AiMeetingSummaryResult("요약", List.of(),
			List.of(new AiMeetingActionItem("일 1", 11L, null), new AiMeetingActionItem("일 2", 12L, null)),
			List.of());

		AiMeetingSummaryResult withNull = normalizer.normalize(
			new AiMeetingSummaryRequest(7L, null, null, "회의", null), result);
		AiMeetingSummaryResult withEmpty = normalizer.normalize(request(), result);

		assertThat(withNull.actionItems()).allSatisfy(item -> assertThat(item.assigneeUserId()).isNull());
		assertThat(withEmpty.actionItems()).allSatisfy(item -> assertThat(item.assigneeUserId()).isNull());
		assertThat(withNull.warnings().get(0)).contains("2건");
	}

	@Test
	@DisplayName("AI가 쓴 내용은 경고 문구에 넣지 않는다")
	void warningDoesNotContainAiText() {
		AiMeetingSummaryResult result = new AiMeetingSummaryResult("요약", List.of(),
			List.of(new AiMeetingActionItem("SECRET-내용", 999L, null)), List.of());

		AiMeetingSummaryResult normalized = normalizer.normalize(request(member(11L)), result);

		assertThat(normalized.warnings()).noneMatch(warning -> warning.contains("SECRET"));
	}

	@Test
	@DisplayName("결과가 null이면 null을 돌려주고, 목록이 null이면 빈 목록으로 만든다")
	void handlesNulls() {
		assertThat(normalizer.normalize(request(), null)).isNull();

		AiMeetingSummaryResult normalized = normalizer.normalize(request(),
			new AiMeetingSummaryResult(null, null, null, null));

		assertThat(normalized.summary()).isNull();
		assertThat(normalized.decisions()).isEmpty();
		assertThat(normalized.actionItems()).isEmpty();
		assertThat(normalized.warnings()).isEmpty();
	}

	private static AiMeetingSummaryRequest request(final AiMeetingMember... members) {
		return new AiMeetingSummaryRequest(7L, "회의", null, "회의 메모", List.of(members));
	}

	private static AiMeetingMember member(final Long userId) {
		return new AiMeetingMember(userId, "멤버" + userId);
	}
}
