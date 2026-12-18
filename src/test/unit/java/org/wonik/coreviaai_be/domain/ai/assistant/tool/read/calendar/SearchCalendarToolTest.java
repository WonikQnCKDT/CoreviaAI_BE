package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.ProjectCalendarService;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.result.ProjectCalendarItem;
import org.wonik.coreviaai_be.domain.personal.schedule.service.CalendarService;
import org.wonik.coreviaai_be.domain.personal.schedule.service.result.CalendarItem;
import org.wonik.coreviaai_be.domain.personal.schedule.service.result.CalendarPage;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class SearchCalendarToolTest {

	private static final Long USER_ID = 4L;
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	/** 2026-12-17(목) 12:00 KST. */
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");
	/** 이번 주(2026-12-14 월 ~ 12-20 일)의 한국 0시 경계. */
	private static final Instant WEEK_START = Instant.parse("2026-12-13T15:00:00Z");
	private static final Instant WEEK_END = Instant.parse("2026-12-20T15:00:00Z");

	private final CalendarService calendarService = mock(CalendarService.class);
	private final ProjectCalendarService projectCalendarService = mock(ProjectCalendarService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자(USER·EXECUTIVE). 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	// ===== 내 캘린더(MY) =====

	@Test
	@DisplayName("모델용 일정 제목에서 고객사 값을 가린다")
	void masksCalendarTitle() {
		final CalendarItem item = new CalendarItem(31L, "PERSONAL", "고객사: 가상업체",
			WEEK_START, WEEK_END, true, null, null, null, null);
		returnsMine(new CalendarPage(List.of(item), false));

		final String result = tool(NOW).searchCalendar(null, "THIS_WEEK", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("고객사: ****").doesNotContain("가상업체");
	}

	@Test
	@DisplayName("이번 주는 한국 시간 월요일 0시부터 다음 월요일 0시 전까지 조회한다")
	void thisWeekUsesKoreanMondayToSunday() {
		returnsMine(new CalendarPage(List.of(), false));

		final String result = tool(NOW).searchCalendar(null, "THIS_WEEK", null, null, null, context(new ToolCallCollector()));

		verify(calendarService).find(USER_ID, WEEK_START, WEEK_END, 0, SearchCalendarTool.LIMIT);
		assertThat(result).contains(
			"\"scope\":\"MY\"", "\"today\":\"2026-12-17\"", "\"weekday\":\"THURSDAY\"",
			"\"from\":\"2026-12-14\"", "\"to\":\"2026-12-20\"");
	}

	@ParameterizedTest(name = "{0} → {1} ~ {2}")
	@CsvSource({
		"TODAY, 2026-12-17, 2026-12-17",
		"TOMORROW, 2026-12-18, 2026-12-18",
		"' next_week ', 2026-12-21, 2026-12-27",
		"THIS_MONTH, 2026-12-01, 2026-12-31"
	})
	@DisplayName("기간 종류를 한국 날짜 범위로 바꾸고, 대소문자와 앞뒤 공백은 무시한다")
	void resolvesPeriodsInKoreanDates(final String period, final String from, final String to) {
		returnsMine(new CalendarPage(List.of(), false));

		final String result = tool(NOW).searchCalendar(null, period, null, null, null, context(new ToolCallCollector()));

		verify(calendarService).find(USER_ID, startOf(from), endOf(to), 0, SearchCalendarTool.LIMIT);
		assertThat(result).contains("\"from\":\"" + from + "\"", "\"to\":\"" + to + "\"");
	}

	@Test
	@DisplayName("UTC로는 전날이어도 한국 날짜 기준으로 오늘을 정한다(자정 직전·직후)")
	void todayFollowsKoreanMidnight() {
		returnsMine(new CalendarPage(List.of(), false));

		final String justAfter = tool(Instant.parse("2026-12-16T15:00:00Z"))
			.searchCalendar(null, "TODAY", null, null, null, context(new ToolCallCollector()));
		final String justBefore = tool(Instant.parse("2026-12-16T14:59:59Z"))
			.searchCalendar(null, "TODAY", null, null, null, context(new ToolCallCollector()));

		assertThat(justAfter).contains("\"today\":\"2026-12-17\"");
		assertThat(justBefore).contains("\"today\":\"2026-12-16\"");
		verify(calendarService).find(USER_ID,
			Instant.parse("2026-12-16T15:00:00Z"), Instant.parse("2026-12-17T15:00:00Z"), 0, SearchCalendarTool.LIMIT);
		verify(calendarService).find(USER_ID,
			Instant.parse("2026-12-15T15:00:00Z"), Instant.parse("2026-12-16T15:00:00Z"), 0, SearchCalendarTool.LIMIT);
	}

	@Test
	@DisplayName("직접 지정한 기간은 양끝 날짜를 포함하고 31일까지 허용한다")
	void customRangeAllowsThirtyOneDaysInclusive() {
		returnsMine(new CalendarPage(List.of(), false));

		final String result = tool(NOW)
			.searchCalendar(null, "CUSTOM", "2026-12-01", "2026-12-31", null, context(new ToolCallCollector()));

		verify(calendarService).find(USER_ID,
			Instant.parse("2026-11-30T15:00:00Z"), Instant.parse("2026-12-31T15:00:00Z"), 0, SearchCalendarTool.LIMIT);
		assertThat(result).contains("\"from\":\"2026-12-01\"", "\"to\":\"2026-12-31\"");
	}

	@ParameterizedTest(name = "period={0}, from={1}, to={2}")
	@CsvSource(nullValues = "NULL", value = {
		"NULL, NULL, NULL",
		"'', NULL, NULL",
		"YESTERDAY, NULL, NULL",
		"CUSTOM, 2026-12-01, NULL",
		"CUSTOM, 2026-12-10, 2026-12-09",
		"CUSTOM, 2026-12-01, 2027-01-01",
		"CUSTOM, 2026-02-30, 2026-03-01",
		"CUSTOM, 20261218, 2026-12-19",
		"CUSTOM, +99999-01-01, +99999-01-02"
	})
	@DisplayName("잘못된 기간 입력은 조회하지 않고 INVALID_PERIOD를 돌려준다")
	void rejectsInvalidPeriodWithoutQuery(final String period, final String from, final String to) {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchCalendar(null, period, from, to, null, context(collector));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_PERIOD\"}");
		assertThat(collector.searched()).isFalse();
		verifyNoInteractions(calendarService, projectCalendarService);
	}

	@Test
	@DisplayName("내 캘린더는 개인 일정과 담당 업무를 시간 형식과 출처(근거 링크)와 함께 돌려주고, 시스템 역할 확인은 하지 않는다")
	void returnsMyItemsWithSources() {
		final CalendarItem meeting = new CalendarItem(31L, "PERSONAL", "설계 리뷰",
			Instant.parse("2026-12-18T05:00:00Z"), Instant.parse("2026-12-18T06:00:00Z"), false, null, null, null, null);
		final CalendarItem task = new CalendarItem(120L, "TASK", "권한 설계",
			Instant.parse("2026-12-14T15:00:00Z"), Instant.parse("2026-12-19T15:00:00Z"), true, 7L, "IN_PROGRESS", 60, 90L);
		returnsMine(new CalendarPage(List.of(meeting, task), false));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchCalendar("MY", "THIS_WEEK", null, null, null, context(collector));

		assertThat(result)
			.contains("\"kind\":\"PERSONAL_EVENT\"", "\"start\":\"2026-12-18T14:00\"", "\"end\":\"2026-12-18T15:00\"")
			.contains("\"kind\":\"TASK\"", "\"start\":\"2026-12-15\"", "\"end\":\"2026-12-19\"")
			.contains("\"status\":\"IN_PROGRESS\"", "\"progress\":60", "\"projectId\":7", "\"hasMore\":false")
			.doesNotContain("spentMinutes");
		assertThat(collector.searched()).isTrue();
		assertThat(collector.sources()).extracting(AgentSource::type, AgentSource::sourceId, AgentSource::date)
			.containsExactly(
				tuple(AgentSourceType.PERSONAL_EVENT, 31L, LocalDate.of(2026, 12, 18)),
				tuple(AgentSourceType.TASK, 120L, LocalDate.of(2026, 12, 15)));
		verifyNoInteractions(projectCalendarService, projectDataGuard);
	}

	@Test
	@DisplayName("계약 밖 종류는 결과와 출처에서 빼고, 긴 제목은 줄이며, 남은 결과가 있으면 hasMore=true로 알린다")
	void skipsUnknownSourceAndReportsMore() {
		final CalendarItem milestone = new CalendarItem(9L, "MILESTONE", "중간 보고",
			Instant.parse("2026-12-15T00:00:00Z"), Instant.parse("2026-12-15T01:00:00Z"), false, 7L, null, null, null);
		final CalendarItem longTitle = new CalendarItem(32L, "PERSONAL", "가".repeat(150),
			Instant.parse("2026-12-16T00:00:00Z"), Instant.parse("2026-12-16T01:00:00Z"), false, null, null, null, null);
		returnsMine(new CalendarPage(List.of(milestone, longTitle), true));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchCalendar(null, "THIS_WEEK", null, null, null, context(collector));

		assertThat(result)
			.doesNotContain("중간 보고")
			.contains("\"title\":\"" + "가".repeat(SearchCalendarTool.TITLE_LENGTH) + "\"")
			.contains("\"hasMore\":true");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(32L);
	}

	@Test
	@DisplayName("로그인 정보가 없으면 조회하지 않고 UNAUTHORIZED를 돌려준다")
	void rejectsWithoutUser() {
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		final String result = tool(NOW).searchCalendar(null, "TODAY", null, null, null, noUser);

		assertThat(result).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(calendarService, projectCalendarService);
	}

	@Test
	@DisplayName("내 캘린더 서비스 오류는 원문 메시지 없이 오류 코드만 돌려준다")
	void hidesMyServiceErrorMessage() {
		when(calendarService.find(anyLong(), any(Instant.class), any(Instant.class), anyInt(), anyInt()))
			.thenThrow(new CustomException(ErrorCode.USER_NOT_FOUND));

		final String result = tool(NOW).searchCalendar(null, "TODAY", null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"CALENDAR_UNAVAILABLE\"}");
	}

	// ===== 프로젝트 캘린더(PROJECT) =====

	@Test
	@DisplayName("PROJECT는 projectId가 없으면 현재 화면의 프로젝트로 조회하고, 일정과 업무를 출처와 함께 돌려준다")
	void projectUsesScreenProjectAndReturnsItems() {
		final ProjectCalendarItem review = new ProjectCalendarItem("EVENT", 51L, "중간 보고",
			Instant.parse("2026-12-18T01:00:00Z"), Instant.parse("2026-12-18T02:00:00Z"), false);
		final ProjectCalendarItem task = new ProjectCalendarItem("TASK", 120L, "권한 설계",
			Instant.parse("2026-12-14T15:00:00Z"), Instant.parse("2026-12-19T15:00:00Z"), true);
		returnsProject(List.of(review, task));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchCalendar("PROJECT", "THIS_WEEK", null, null, null, contextOnProject(collector, 7L));

		verify(projectCalendarService).find(USER_ID, 7L, WEEK_START, WEEK_END);
		verifyNoInteractions(calendarService);
		assertThat(result)
			.contains("\"scope\":\"PROJECT\"", "\"projectId\":7", "\"hasMore\":false")
			.contains("\"kind\":\"PROJECT_EVENT\"", "\"start\":\"2026-12-18T10:00\"", "\"end\":\"2026-12-18T11:00\"")
			.contains("\"kind\":\"TASK\"", "\"start\":\"2026-12-15\"", "\"end\":\"2026-12-19\"")
			.doesNotContain("\"progress\"");
		assertThat(collector.searched()).isTrue();
		assertThat(collector.sources()).extracting(AgentSource::type, AgentSource::sourceId, AgentSource::date)
			.containsExactly(
				tuple(AgentSourceType.PROJECT_EVENT, 51L, LocalDate.of(2026, 12, 18)),
				tuple(AgentSourceType.TASK, 120L, LocalDate.of(2026, 12, 15)));
	}

	@Test
	@DisplayName("모델이 준 projectId가 화면 프로젝트보다 우선하고, scope는 대소문자와 공백을 무시한다")
	void explicitProjectIdWins() {
		returnsProject(List.of());

		tool(NOW).searchCalendar(" project ", "THIS_WEEK", null, null, 9L, contextOnProject(new ToolCallCollector(), 7L));

		verify(projectCalendarService).find(USER_ID, 9L, WEEK_START, WEEK_END);
	}

	@Test
	@DisplayName("모델이 projectId를 0으로 보내면 지정하지 않은 것으로 보고 현재 화면의 프로젝트를 쓴다")
	void zeroProjectIdUsesScreenProject() {
		returnsProject(List.of());

		tool(NOW).searchCalendar("PROJECT", "THIS_WEEK", null, null, 0L, contextOnProject(new ToolCallCollector(), 7L));

		verify(projectCalendarService).find(USER_ID, 7L, WEEK_START, WEEK_END);
	}

	@Test
	@DisplayName("어느 프로젝트인지 알 수 없으면 조회하지 않고 PROJECT_REQUIRED를 돌려준다")
	void requiresProject() {
		final String noProject = tool(NOW)
			.searchCalendar("PROJECT", "THIS_WEEK", null, null, null, context(new ToolCallCollector()));
		final String zeroProject = tool(NOW)
			.searchCalendar("PROJECT", "THIS_WEEK", null, null, 0L, context(new ToolCallCollector()));

		assertThat(noProject).isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
		assertThat(zeroProject).isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
		verifyNoInteractions(calendarService, projectCalendarService);
	}

	@Test
	@DisplayName("시스템 관리자는 프로젝트 API처럼 PROJECT 조회가 막히고, 프로젝트를 되묻지 않고 바로 거절한다")
	void blocksSystemAdminFromProject() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String onProjectScreen = tool(NOW)
			.searchCalendar("PROJECT", "THIS_WEEK", null, null, null, contextOnProject(collector, 7L));
		final String withoutProject = tool(NOW)
			.searchCalendar("PROJECT", "THIS_WEEK", null, null, null, context(collector));

		assertThat(onProjectScreen).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		assertThat(withoutProject).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		assertThat(collector.searched()).isFalse();
		verifyNoInteractions(calendarService, projectCalendarService);
	}

	@Test
	@DisplayName("시스템 역할을 확인하지 못하면 원문 없이 CALENDAR_UNAVAILABLE을 돌려주고 조회하지 않는다")
	void guardFailureHidesMessage() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenThrow(new CustomException(ErrorCode.USER_NOT_FOUND));

		final String result = tool(NOW)
			.searchCalendar("PROJECT", "THIS_WEEK", null, null, 7L, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"CALENDAR_UNAVAILABLE\"}");
		verifyNoInteractions(projectCalendarService);
	}

	@ParameterizedTest(name = "{0} → {1}")
	@CsvSource({
		"FEATURE_DISABLED, PROJECT_CALENDAR_DISABLED",
		"PROJECT_NOT_FOUND, PROJECT_NOT_FOUND",
		"USER_NOT_FOUND, CALENDAR_UNAVAILABLE"
	})
	@DisplayName("프로젝트 캘린더 서비스 오류는 원문 없이 다음 행동을 고를 수 있는 코드로 바꾼다")
	void mapsProjectErrors(final ErrorCode thrown, final String expected) {
		when(projectCalendarService.find(anyLong(), anyLong(), any(Instant.class), any(Instant.class)))
			.thenThrow(new CustomException(thrown));

		final String result = tool(NOW)
			.searchCalendar("PROJECT", "TODAY", null, null, null, contextOnProject(new ToolCallCollector(), 7L));

		assertThat(result).isEqualTo("{\"error\":\"" + expected + "\"}");
	}

	@Test
	@DisplayName("프로젝트 결과가 15건을 넘으면 15건만 보내고 hasMore=true로 알린다")
	void projectCutsAtLimit() {
		final List<ProjectCalendarItem> sixteen = IntStream.rangeClosed(1, SearchCalendarTool.LIMIT + 1)
			.mapToObj(i -> new ProjectCalendarItem("TASK", i, "업무 " + i, WEEK_START, WEEK_END, true))
			.toList();
		returnsProject(sixteen);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchCalendar("PROJECT", "THIS_WEEK", null, null, null, contextOnProject(collector, 7L));

		assertThat(result.split("\"kind\":", -1)).hasSize(SearchCalendarTool.LIMIT + 1);
		assertThat(result).contains("\"hasMore\":true");
		assertThat(collector.sources()).hasSize(SearchCalendarTool.LIMIT);
	}

	@Test
	@DisplayName("scope가 MY·PROJECT가 아니면 조회하지 않고 INVALID_SCOPE를 돌려준다")
	void rejectsUnknownScope() {
		final String result = tool(NOW)
			.searchCalendar("TEAM", "THIS_WEEK", null, null, null, contextOnProject(new ToolCallCollector(), 7L));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_SCOPE\"}");
		verifyNoInteractions(calendarService, projectCalendarService);
	}

	// ===== 도우미 =====

	private SearchCalendarTool tool(final Instant now) {
		return new SearchCalendarTool(calendarService, projectCalendarService, projectDataGuard,
			Clock.fixed(now, ZoneOffset.UTC), new AssistantTextMasker(""));
	}

	private void returnsMine(final CalendarPage page) {
		when(calendarService.find(anyLong(), any(Instant.class), any(Instant.class), anyInt(), anyInt())).thenReturn(page);
	}

	private void returnsProject(final List<ProjectCalendarItem> items) {
		when(projectCalendarService.find(anyLong(), anyLong(), any(Instant.class), any(Instant.class))).thenReturn(items);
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

	private static Instant startOf(final String date) {
		return LocalDate.parse(date).atStartOfDay(KST).toInstant();
	}

	private static Instant endOf(final String date) {
		return LocalDate.parse(date).plusDays(1).atStartOfDay(KST).toInstant();
	}
}
