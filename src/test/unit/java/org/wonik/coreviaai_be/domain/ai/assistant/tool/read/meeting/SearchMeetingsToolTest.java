package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.MeetingItemSource;
import org.wonik.coreviaai_be.domain.feature.meeting.service.MeetingService;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingActionItemResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDecisionResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;

class SearchMeetingsToolTest {

	private static final Long USER_ID = 4L;
	private static final Long PROJECT_ID = 7L;
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	/** 2026-12-17(목) 12:00 한국 시간. 이번 주는 12/14~12/20, 지난 주는 12/7~12/13이다. */
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

	private final MeetingService meetingService = mock(MeetingService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final SearchMeetingsTool tool =
		new SearchMeetingsTool(meetingService, projectDataGuard, Clock.fixed(NOW, ZoneOffset.UTC),
			new AssistantTextMasker(""));

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자. 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	@Test
	@DisplayName("회의록을 검색해도 제목, 발췌문, 결정 사항, 할 일의 값은 가린다")
	void masksSearchDetails() {
		returnsPage(List.of(summary(31L, "고객사: 가상업체", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, "고객사: 가상업체", "2026-12-15T14:00", "검토 일정\n공정명: 가상공정",
			List.of(decision("김서연 승인")), List.of(action("박세훈 확인", null, ActionItemStatus.OPEN, null))));

		final String result = tool.searchMeetings(PROJECT_ID, "검토", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("고객사: ****", "공정명: ****", "검토 일정", "**** 승인", "**** 확인")
			.doesNotContain("가상업체", "가상공정", "김서연", "박세훈");
	}

	@Test
	@DisplayName("검색어로 찾은 회의의 제목·시각·결정 사항·액션아이템만 보내고 담당자·작성자 이름은 보내지 않는다")
	void sendsOnlyAllowedFields() {
		returnsPage(List.of(summary(31L, "권한 정책 회의", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, "권한 정책 회의", "2026-12-15T14:00", "본문입니다",
			List.of(decision("권한을 3단계로 줄인다")),
			List.of(action("권한 설계서 수정", "2026-12-20", ActionItemStatus.OPEN, null))));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchMeetings(PROJECT_ID, "권한", null, null, null, context(collector));

		verify(meetingService).findPage(USER_ID, PROJECT_ID, "권한", null, SearchMeetingsTool.PAGE_SIZE);
		assertThat(result)
			.contains("\"projectId\":7", "\"query\":\"권한\"", "\"matched\":1", "\"hasMore\":false", "\"complete\":true")
			.contains("\"kind\":\"MEETING\",\"id\":31,\"title\":\"권한 정책 회의\",\"heldAt\":\"2026-12-15T14:00\"")
			.contains("\"decisions\":[\"권한을 3단계로 줄인다\"]", "\"decisionsTruncated\":false")
			.contains("\"actionItems\":[{\"content\":\"권한 설계서 수정\",\"dueDate\":\"2026-12-20\","
				+ "\"status\":\"OPEN\",\"linkedTaskId\":null}]")
			.doesNotContain("김서연", "박세훈", "작성자", "참석자", "본문입니다", "excerpt");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.MEETING, 31L, "권한 정책 회의", null, LocalDate.parse("2026-12-15")));
	}

	@Test
	@DisplayName("회의를 찾아도 '조회했음'을 표시하지 않는다(0건이어도 최종 답이 '관련 문서 없음'으로 바뀌지 않게)")
	void doesNotMarkSearched() {
		returnsPage(List.of(summary(31L, "권한 정책 회의", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, "권한 정책 회의", "2026-12-15T14:00", "", List.of(), List.of()));
		final ToolCallCollector found = new ToolCallCollector();

		tool.searchMeetings(PROJECT_ID, "권한", null, null, null, context(found));

		assertThat(found.searched()).isFalse();

		returnsPage(List.of(), null, false);
		final ToolCallCollector none = new ToolCallCollector();

		final String result = tool.searchMeetings(PROJECT_ID, "없는말", null, null, null, context(none));

		assertThat(result).contains("\"matched\":0", "\"complete\":true", "\"items\":[]");
		assertThat(none.searched()).isFalse();
		assertThat(none.sources()).isEmpty();
	}

	@Test
	@DisplayName("이번 주(월~일)를 물으면 그 기간의 회의만 남기고 기간을 결과에 밝힌다")
	void filtersByThisWeek() {
		returnsPage(List.of(
			summary(1L, "다음 주 회의", "2026-12-21T10:00"),
			summary(2L, "이번 주 회의", "2026-12-15T14:00"),
			summary(3L, "지난 주 회의", "2026-12-10T10:00")), null, false);
		returnsAnyDetail();

		final String result = tool.searchMeetings(PROJECT_ID, null, "THIS_WEEK", null, null, context(new ToolCallCollector()));

		assertThat(result)
			.contains("\"query\":null", "\"today\":\"2026-12-17\"", "\"from\":\"2026-12-14\"", "\"to\":\"2026-12-20\"", "\"matched\":1")
			.contains("\"id\":2")
			.doesNotContain("\"id\":1,", "\"id\":3,");
		verify(meetingService).findPage(USER_ID, PROJECT_ID, "", null, SearchMeetingsTool.PAGE_SIZE);
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}~{2}")
	@CsvSource(delimiter = '|', value = {
		"LAST_WEEK|2026-12-07|2026-12-13",
		"THIS_MONTH|2026-12-01|2026-12-31",
		"LAST_MONTH|2026-11-01|2026-11-30"
	})
	@DisplayName("지난 주·이번 달·지난 달 기간을 한국 날짜로 계산한다")
	void calculatesPeriods(final String period, final String from, final String to) {
		returnsPage(List.of(), null, false);

		final String result = tool.searchMeetings(PROJECT_ID, null, period, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"from\":\"" + from + "\"", "\"to\":\"" + to + "\"");
	}

	@Test
	@DisplayName("기간 종류를 안 보내면 기간 제한 없이 모든 날짜를 대상으로 한다")
	void defaultsToAnyPeriod() {
		returnsPage(List.of(
			summary(1L, "올해 회의", "2026-12-15T14:00"),
			summary(2L, "옛날 회의", "2025-01-10T10:00")), null, false);
		returnsAnyDetail();

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"from\":null", "\"to\":null", "\"matched\":2");
	}

	@Test
	@DisplayName("CUSTOM으로 하루를 지정하면 한국 시간 기준 그날의 회의만 남긴다(UTC로는 전날인 새벽 회의 포함)")
	void filtersCustomDayInKst() {
		returnsPage(List.of(
			summary(1L, "새벽 회의", "2026-12-15T00:30"),
			summary(2L, "한밤 회의", "2026-12-15T23:30"),
			summary(3L, "다음날 새벽 회의", "2026-12-16T00:10"),
			summary(4L, "전날 회의", "2026-12-14T23:50")), null, false);
		returnsAnyDetail();

		final String result = tool.searchMeetings(PROJECT_ID, null, "CUSTOM", "2026-12-15", "2026-12-15",
			context(new ToolCallCollector()));

		assertThat(result).contains("\"matched\":2", "\"id\":1,", "\"id\":2,").doesNotContain("\"id\":3,", "\"id\":4,");
	}

	@Test
	@DisplayName("검색어가 본문에만 있으면 검색어 주변 본문 일부(excerpt)를 함께 보낸다")
	void sendsExcerptWhenOnlyBodyMentionsKeyword() {
		returnsPage(List.of(summary(31L, "정기 회의", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, "정기 회의", "2026-12-15T14:00",
			"오늘은 보안등급 기준을 다시 논의했다.\n현장 불편이 많아 단순화하기로 했다.", List.of(), List.of()));

		final String result = tool.searchMeetings(PROJECT_ID, "보안등급", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"excerpt\":\"오늘은 보안등급 기준을 다시 논의했다. 현장 불편이 많아 단순화하기로 했다.\"");
	}

	@Test
	@DisplayName("검색어가 제목·결정 사항·액션아이템 중 하나에 있으면 본문은 보내지 않는다")
	void skipsExcerptWhenKeywordIsInTitleDecisionOrAction() {
		returnsPage(List.of(
			summary(1L, "보안등급 회의", "2026-12-15T14:00"),
			summary(2L, "정기 회의", "2026-12-15T15:00"),
			summary(3L, "주간 회의", "2026-12-15T16:00")), null, false);
		when(meetingService.get(USER_ID, PROJECT_ID, 1L)).thenReturn(detail(1L, "보안등급 회의", "2026-12-15T14:00",
			"본문에도 보안등급이 있다", List.of(), List.of()));
		when(meetingService.get(USER_ID, PROJECT_ID, 2L)).thenReturn(detail(2L, "정기 회의", "2026-12-15T15:00",
			"본문에도 보안등급이 있다", List.of(decision("보안등급을 3단계로 한다")), List.of()));
		when(meetingService.get(USER_ID, PROJECT_ID, 3L)).thenReturn(detail(3L, "주간 회의", "2026-12-15T16:00",
			"본문에도 보안등급이 있다", List.of(),
			List.of(action("보안등급 표 작성", "2026-12-20", ActionItemStatus.OPEN, null))));

		final String result = tool.searchMeetings(PROJECT_ID, "보안등급", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"matched\":3").doesNotContain("excerpt", "본문에도");
	}

	@Test
	@DisplayName("본문 일부는 300자를 넘지 않고 검색어를 포함하며, 대소문자는 구분하지 않는다")
	void excerptIsShortAndCaseInsensitive() {
		final String content = "가".repeat(400) + "Access Control" + "나".repeat(400);

		final String excerpt = SearchMeetingsTool.excerpt(content, "access control");

		assertThat(excerpt).isNotNull();
		assertThat(excerpt.length()).isLessThanOrEqualTo(SearchMeetingsTool.EXCERPT_LENGTH);
		assertThat(excerpt).contains("Access Control");
		assertThat(SearchMeetingsTool.excerpt("검색어가 앞에 있다", "검색어")).isEqualTo("검색어가 앞에 있다");
	}

	@Test
	@DisplayName("본문이 비었거나 검색어가 본문에 없으면 본문 일부를 만들지 않는다")
	void excerptIsNullWithoutMatch() {
		assertThat(SearchMeetingsTool.excerpt(null, "권한")).isNull();
		assertThat(SearchMeetingsTool.excerpt("  ", "권한")).isNull();
		assertThat(SearchMeetingsTool.excerpt("관련 없는 본문", "권한")).isNull();
		assertThat(SearchMeetingsTool.excerpt("본문", "")).isNull();
	}

	@Test
	@DisplayName("상세는 최신 5개까지만 열고, 나머지는 matched·hasMore로 알린다")
	void opensOnlyLatestFive() {
		returnsPage(IntStream.rangeClosed(1, 7)
			.mapToObj(i -> summary((long) i, "회의 " + i, "2026-12-15T14:00"))
			.toList(), null, false);
		returnsAnyDetail();

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector()));

		verify(meetingService, times(SearchMeetingsTool.DETAIL_LIMIT)).get(anyLong(), anyLong(), anyLong());
		assertThat(result).contains("\"matched\":7", "\"hasMore\":true", "\"complete\":true");
	}

	@Test
	@DisplayName("결정 사항·액션아이템이 상한을 넘으면 상한까지만 보내고 잘렸다고 알린다")
	void truncatesLongLists() {
		returnsPage(List.of(summary(31L, "긴 회의", "2026-12-15T14:00")), null, false);
		final List<MeetingDecisionResult> decisions = IntStream.rangeClosed(1, SearchMeetingsTool.MAX_DECISIONS + 2)
			.mapToObj(i -> decision("결정 " + i)).toList();
		final List<MeetingActionItemResult> actions = IntStream.rangeClosed(1, SearchMeetingsTool.MAX_ACTION_ITEMS + 2)
			.mapToObj(i -> action("할 일 " + i, null, ActionItemStatus.OPEN, null)).toList();
		returnsDetail(detail(31L, "긴 회의", "2026-12-15T14:00", "", decisions, actions));

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result)
			.contains("결정 " + SearchMeetingsTool.MAX_DECISIONS, "\"decisionsTruncated\":true",
				"할 일 " + SearchMeetingsTool.MAX_ACTION_ITEMS, "\"actionItemsTruncated\":true")
			.doesNotContain("결정 " + (SearchMeetingsTool.MAX_DECISIONS + 1),
				"할 일 " + (SearchMeetingsTool.MAX_ACTION_ITEMS + 1));
	}

	@Test
	@DisplayName("한 줄이 150자를 넘으면 150자까지만 보낸다")
	void shortensLongText() {
		returnsPage(List.of(summary(31L, "회의", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, "회의", "2026-12-15T14:00", "",
			List.of(decision("가".repeat(SearchMeetingsTool.TEXT_LENGTH + 50))), List.of()));

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result)
			.contains("가".repeat(SearchMeetingsTool.TEXT_LENGTH))
			.doesNotContain("가".repeat(SearchMeetingsTool.TEXT_LENGTH + 1));
	}

	@Test
	@DisplayName("회의 내용이 길면 가드의 4000자 안에 들어오는 회의까지만 담고, 담지 않은 회의는 출처도 달지 않는다")
	void keepsResultWithinBudget() {
		returnsPage(IntStream.rangeClosed(1, 5)
			.mapToObj(i -> summary((long) i, "긴 회의 " + i, "2026-12-15T14:00"))
			.toList(), null, false);
		when(meetingService.get(anyLong(), anyLong(), anyLong())).thenAnswer(invocation -> {
			final Long id = invocation.getArgument(2);
			return detail(id, "긴 회의 " + id, "2026-12-15T14:00", "",
				IntStream.rangeClosed(1, SearchMeetingsTool.MAX_DECISIONS)
					.mapToObj(i -> decision("가".repeat(SearchMeetingsTool.TEXT_LENGTH))).toList(),
				IntStream.rangeClosed(1, SearchMeetingsTool.MAX_ACTION_ITEMS)
					.mapToObj(i -> action("나".repeat(SearchMeetingsTool.TEXT_LENGTH), "2026-12-20",
						ActionItemStatus.OPEN, null)).toList());
		});
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchMeetings(PROJECT_ID, "긴", null, null, null, context(collector));

		assertThat(result.length()).isLessThanOrEqualTo(ToolResultLimiter.DEFAULT_MAX_CHARS);
		assertThat(result).contains("\"matched\":5", "\"hasMore\":true").doesNotContain("[truncated]");
		assertThat(collector.sources().size()).isLessThan(5).isGreaterThanOrEqualTo(1);
	}

	@Test
	@DisplayName("내용이 아주 길어도 첫 회의는 항상 담는다")
	void alwaysKeepsFirstMeeting() {
		returnsPage(List.of(summary(31L, "회의", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, "회의", "2026-12-15T14:00", "",
			IntStream.rangeClosed(1, SearchMeetingsTool.MAX_DECISIONS)
				.mapToObj(i -> decision("가".repeat(SearchMeetingsTool.TEXT_LENGTH))).toList(),
			IntStream.rangeClosed(1, SearchMeetingsTool.MAX_ACTION_ITEMS)
				.mapToObj(i -> action("나".repeat(SearchMeetingsTool.TEXT_LENGTH), "2026-12-20",
					ActionItemStatus.OPEN, null)).toList()));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(collector));

		assertThat(result).contains("\"id\":31", "\"matched\":1", "\"hasMore\":false");
		assertThat(result.length()).isLessThanOrEqualTo(ToolResultLimiter.DEFAULT_MAX_CHARS);
		assertThat(collector.sources()).hasSize(1);
	}

	@Test
	@DisplayName("액션아이템의 마감일이 없거나 업무로 바뀐 경우(연결 업무 ID, 상태)를 그대로 보낸다")
	void sendsActionStatusAndLinkedTask() {
		returnsPage(List.of(summary(31L, "회의", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, "회의", "2026-12-15T14:00", "", List.of(), List.of(
			action("업무로 바꾼 일", "2026-12-18", ActionItemStatus.CONVERTED, 201L),
			action("마감 없는 일", null, ActionItemStatus.DISMISSED, null))));

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result)
			.contains("{\"content\":\"업무로 바꾼 일\",\"dueDate\":\"2026-12-18\",\"status\":\"CONVERTED\",\"linkedTaskId\":201}")
			.contains("{\"content\":\"마감 없는 일\",\"dueDate\":null,\"status\":\"DISMISSED\",\"linkedTaskId\":null}");
	}

	@Test
	@DisplayName("목록을 최대 3페이지까지만 읽고, 더 있으면 complete=false·hasMore=true로 알린다")
	void stopsAfterMaxPages() {
		final CursorPage<MeetingSummaryResult> first = page(List.of(summary(1L, "회의 1", "2026-12-15T14:00")), "c1", true);
		final CursorPage<MeetingSummaryResult> second = page(List.of(summary(2L, "회의 2", "2026-12-14T14:00")), "c2", true);
		final CursorPage<MeetingSummaryResult> third = page(List.of(summary(3L, "회의 3", "2026-12-13T14:00")), "c3", true);
		when(meetingService.findPage(anyLong(), anyLong(), anyString(), any(), anyInt()))
			.thenReturn(first, second, third);
		returnsAnyDetail();

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector()));

		verify(meetingService, times(SearchMeetingsTool.MAX_PAGES)).findPage(anyLong(), anyLong(), anyString(), any(), anyInt());
		verify(meetingService).findPage(USER_ID, PROJECT_ID, "", "c1", SearchMeetingsTool.PAGE_SIZE);
		verify(meetingService).findPage(USER_ID, PROJECT_ID, "", "c2", SearchMeetingsTool.PAGE_SIZE);
		assertThat(result).contains("\"matched\":3", "\"complete\":false", "\"hasMore\":true");
	}

	@Test
	@DisplayName("최신순이라, 읽은 페이지가 기간 시작보다 오래된 회의까지 가면 더 읽지 않고 complete=true로 끝낸다")
	void stopsWhenPageReachesBeforePeriod() {
		when(meetingService.findPage(anyLong(), anyLong(), anyString(), any(), anyInt())).thenReturn(page(List.of(
			summary(1L, "이번 주 회의", "2026-12-15T14:00"),
			summary(2L, "옛날 회의", "2026-12-01T14:00")), "c1", true));
		returnsAnyDetail();

		final String result = tool.searchMeetings(PROJECT_ID, null, "THIS_WEEK", null, null, context(new ToolCallCollector()));

		verify(meetingService, times(1)).findPage(anyLong(), anyLong(), anyString(), any(), anyInt());
		assertThat(result).contains("\"matched\":1", "\"complete\":true", "\"hasMore\":false");
	}

	@Test
	@DisplayName("목록을 읽은 뒤 사라진 회의는 건너뛰고, 모두 못 열면 오류를 알린다")
	void skipsMeetingsThatCannotBeOpened() {
		returnsPage(List.of(summary(1L, "사라진 회의", "2026-12-15T14:00"), summary(2L, "남은 회의", "2026-12-15T15:00")), null, false);
		when(meetingService.get(USER_ID, PROJECT_ID, 1L)).thenThrow(new CustomException(ErrorCode.MEETING_NOT_FOUND));
		when(meetingService.get(USER_ID, PROJECT_ID, 2L))
			.thenReturn(detail(2L, "남은 회의", "2026-12-15T15:00", "", List.of(), List.of()));

		final ToolCallCollector collector = new ToolCallCollector();
		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(collector));

		assertThat(result).contains("\"id\":2").doesNotContain("사라진 회의");
		assertThat(collector.sources()).hasSize(1);

		when(meetingService.get(USER_ID, PROJECT_ID, 2L)).thenThrow(new CustomException(ErrorCode.MEETING_NOT_FOUND));

		assertThat(tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"MEETINGS_UNAVAILABLE\"}");
	}

	@Test
	@DisplayName("프로젝트 ID를 비우거나 0으로 보내면 현재 화면의 프로젝트를 쓴다")
	void usesScreenProjectWhenIdIsEmpty() {
		returnsPage(List.of(), null, false);

		tool.searchMeetings(null, null, null, null, null, contextOnProject(new ToolCallCollector(), 9L));
		tool.searchMeetings(0L, null, null, null, null, contextOnProject(new ToolCallCollector(), 9L));

		verify(meetingService, times(2)).findPage(USER_ID, 9L, "", null, SearchMeetingsTool.PAGE_SIZE);
	}

	@Test
	@DisplayName("프로젝트 ID도 화면 프로젝트도 없으면 서비스를 부르지 않고 PROJECT_REQUIRED를 돌려준다")
	void requiresProject() {
		final String result = tool.searchMeetings(null, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
		verifyNoInteractions(meetingService);
	}

	@Test
	@DisplayName("시스템 관리자는 프로젝트 데이터를 볼 수 없어 서비스를 부르기 전에 막는다")
	void blocksSystemAdmin() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchMeetings(PROJECT_ID, "권한", null, null, null, context(collector));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		assertThat(collector.searched()).isFalse();
		verifyNoInteractions(meetingService);
	}

	@Test
	@DisplayName("질문자 정보가 없으면 UNAUTHORIZED를 돌려주고 아무것도 조회하지 않는다")
	void requiresUser() {
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		final String result = tool.searchMeetings(PROJECT_ID, "권한", null, null, null, noUser);

		assertThat(result).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(meetingService, projectDataGuard);
	}

	@Test
	@DisplayName("검색어가 200자를 넘으면 INVALID_QUERY를 돌려준다")
	void rejectsTooLongQuery() {
		final String result = tool.searchMeetings(PROJECT_ID, "가".repeat(201), null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_QUERY\"}");
		verifyNoInteractions(meetingService);
	}

	@ParameterizedTest(name = "[{index}] {0} {1}~{2}")
	@CsvSource(delimiter = '|', value = {
		"NEXT_YEAR||",
		"CUSTOM||",
		"CUSTOM|2026-12-01|",
		"CUSTOM|2026-02-30|2026-03-01",
		"CUSTOM|2026-12-10|2026-12-01",
		"CUSTOM|2025-01-01|2026-12-31",
		"CUSTOM|12/01|12/05"
	})
	@DisplayName("알 수 없는 기간 종류, 없거나 잘못된 날짜, 거꾸로 된 기간, 366일을 넘는 기간은 INVALID_PERIOD로 거절한다")
	void rejectsInvalidPeriod(final String period, final String from, final String to) {
		final String result = tool.searchMeetings(PROJECT_ID, null, period, from, to, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_PERIOD\"}");
		verifyNoInteractions(meetingService);
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', value = {
		"FEATURE_DISABLED|MEETINGS_DISABLED",
		"PROJECT_NOT_FOUND|PROJECT_NOT_FOUND",
		"MEETING_NOT_FOUND|MEETINGS_UNAVAILABLE"
	})
	@DisplayName("회의 서비스 오류는 모델이 다음 행동을 고를 수 있는 코드로만 알리고 원문 메시지는 보내지 않는다")
	void mapsServiceErrors(final ErrorCode code, final String expected) {
		when(meetingService.findPage(anyLong(), anyLong(), anyString(), any(), anyInt())).thenThrow(new CustomException(code));

		final String result = tool.searchMeetings(PROJECT_ID, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"" + expected + "\"}");
	}

	@Test
	@DisplayName("제목이 비어 있는 회의록은 출처 제목을 '회의록'으로 붙인다")
	void usesFallbackSourceTitle() {
		returnsPage(List.of(summary(31L, " ", "2026-12-15T14:00")), null, false);
		returnsDetail(detail(31L, " ", "2026-12-15T14:00", "", List.of(), List.of()));
		final ToolCallCollector collector = new ToolCallCollector();

		tool.searchMeetings(PROJECT_ID, null, null, null, null, context(collector));

		assertThat(collector.sources()).extracting(AgentSource::title).containsExactly("회의록");
	}

	// ===== 도우미 =====

	private void returnsPage(final List<MeetingSummaryResult> items, final String nextCursor, final boolean hasNext) {
		when(meetingService.findPage(anyLong(), anyLong(), anyString(), any(), anyInt()))
			.thenReturn(page(items, nextCursor, hasNext));
	}

	private void returnsDetail(final MeetingDetailResult detail) {
		when(meetingService.get(anyLong(), anyLong(), eq(detail.id()))).thenReturn(detail);
	}

	/** 어떤 회의 ID로 열어도 같은 모양의 빈 상세를 돌려준다. */
	private void returnsAnyDetail() {
		when(meetingService.get(anyLong(), anyLong(), anyLong())).thenAnswer(invocation -> {
			final Long id = invocation.getArgument(2);
			return detail(id, "회의 " + id, "2026-12-15T14:00", "", List.of(), List.of());
		});
	}

	private static CursorPage<MeetingSummaryResult> page(
		final List<MeetingSummaryResult> items,
		final String nextCursor,
		final boolean hasNext
	) {
		return new CursorPage<>(items, nextCursor, hasNext);
	}

	private static MeetingSummaryResult summary(final Long id, final String title, final String heldAtKst) {
		final Instant at = kst(heldAtKst);
		return new MeetingSummaryResult(id, title, at, 2L, "김서연", 1L, at, at);
	}

	private static MeetingDetailResult detail(
		final Long id,
		final String title,
		final String heldAtKst,
		final String content,
		final List<MeetingDecisionResult> decisions,
		final List<MeetingActionItemResult> actionItems
	) {
		final Instant at = kst(heldAtKst);
		return new MeetingDetailResult(id, PROJECT_ID, title, at, content, 2L, "김서연", 1L, List.of(),
			new ArrayList<>(decisions), new ArrayList<>(actionItems), at, at);
	}

	private static MeetingDecisionResult decision(final String content) {
		return new MeetingDecisionResult(1L, content, 0, MeetingItemSource.MANUAL);
	}

	private static MeetingActionItemResult action(
		final String content,
		final String dueDate,
		final ActionItemStatus status,
		final Long taskId
	) {
		return new MeetingActionItemResult(1L, content, 3L, "박세훈", dueDate == null ? null : LocalDate.parse(dueDate),
			status, MeetingItemSource.MANUAL, taskId);
	}

	private static Instant kst(final String dateTime) {
		return LocalDateTime.parse(dateTime).atZone(KST).toInstant();
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector));
	}

	private static ToolContext contextOnProject(final ToolCallCollector collector, final Long projectId) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector,
			ToolContextKeys.PROJECT_ID, projectId));
	}
}