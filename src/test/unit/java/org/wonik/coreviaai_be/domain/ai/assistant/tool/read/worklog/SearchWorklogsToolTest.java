package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.worklog;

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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.coreviaai_be.domain.management.worklog.service.WorklogTaskService;
import org.wonik.coreviaai_be.domain.management.worklog.service.result.WorklogTaskPage;
import org.wonik.coreviaai_be.domain.management.worklog.service.result.WorklogTaskResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class SearchWorklogsToolTest {

	private static final Long USER_ID = 4L;
	/** 2026-12-17(목) 12:00 KST. */
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

	private final WorklogRepository worklogRepository = mock(WorklogRepository.class);
	private final WorklogTaskService worklogTaskService = mock(WorklogTaskService.class);

	/** 기본은 업무 기록이 없는 날. 업무 기록 테스트만 바꾼다. */
	@BeforeEach
	void noTaskRecords() {
		when(worklogTaskService.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt()))
			.thenReturn(new WorklogTaskPage(List.of(), false));
	}

	@Test
	@DisplayName("일지 글과 업무 기록을 돌려주고, 일지마다 출처 한 장을 남긴다")
	void returnsWorklogAndTaskRecords() {
		returnsLogs(log(31L, "2026-12-16", "API 설계 문서 정리"));
		when(worklogTaskService.findOwned(USER_ID, LocalDate.parse("2026-12-16"), 0, SearchWorklogsTool.TASK_RECORD_LIMIT))
			.thenReturn(new WorklogTaskPage(List.of(taskRecord(7L, "로그인 API 구현", 60, 90, false)), false));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("YESTERDAY", null, null, null, context(collector));

		assertThat(result).contains(
			"\"id\":31", "\"date\":\"2026-12-16\"", "API 설계 문서 정리",
			"\"taskId\":7", "로그인 API 구현", "\"progress\":60", "\"spentMinutes\":90", "\"completed\":false");
		assertThat(collector.searched()).isTrue();
		assertThat(collector.sources()).extracting(AgentSource::type, AgentSource::sourceId, AgentSource::date)
			.containsExactly(tuple(AgentSourceType.WORKLOG, 31L, LocalDate.parse("2026-12-16")));
		assertThat(collector.sources().get(0).title()).isEqualTo("2026-12-16 업무일지");
	}

	@Test
	@DisplayName("모델용 일지 글과 업무 기록에서 고객사·담당자 값을 가린다")
	void masksTextSentToModel() {
		returnsLogs(log(31L, "2026-12-16", "고객사: 가상업체"));
		when(worklogTaskService.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt()))
			.thenReturn(new WorklogTaskPage(List.of(taskRecord(7L, "담당자: 가상이름", 10, 30, false)), false));

		final String result = tool().searchWorklogs("YESTERDAY", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("고객사: ****", "담당자: ****").doesNotContain("가상업체").doesNotContain("가상이름");
	}

	@Test
	@DisplayName("일지 글은 400자까지만 모델에 보낸다")
	void cutsLongContent() {
		returnsLogs(log(31L, "2026-12-16", "a".repeat(500)));

		final String result = tool().searchWorklogs("YESTERDAY", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("a".repeat(400)).doesNotContain("a".repeat(401));
	}

	@ParameterizedTest(name = "{0} → {1} ~ {2}")
	@CsvSource({
		"TODAY, 2026-12-17, 2026-12-17",
		"YESTERDAY, 2026-12-16, 2026-12-16",
		"THIS_WEEK, 2026-12-14, 2026-12-20",
		"' last_week ', 2026-12-07, 2026-12-13",
		"THIS_MONTH, 2026-12-01, 2026-12-31",
		"LAST_MONTH, 2026-11-01, 2026-11-30"
	})
	@DisplayName("기간 종류를 한국 날짜 범위로 바꾸고, 대소문자와 앞뒤 공백은 무시한다")
	void resolvesPeriods(final String period, final String from, final String to) {
		returnsLogs();

		final String result = tool().searchWorklogs(period, null, null, null, context(new ToolCallCollector()));

		verify(worklogRepository).findByUserIdAndLogDateBetweenOrderByLogDateAsc(
			USER_ID, LocalDate.parse(from), LocalDate.parse(to));
		assertThat(result).contains(
			"\"today\":\"2026-12-17\"", "\"weekday\":\"THURSDAY\"",
			"\"from\":\"" + from + "\"", "\"to\":\"" + to + "\"", "\"hasMore\":false");
	}

	@Test
	@DisplayName("UTC로는 전날이어도 한국 날짜 기준으로 오늘을 정한다")
	void todayFollowsKoreanMidnight() {
		returnsLogs();

		final String result = new SearchWorklogsTool(worklogRepository, worklogTaskService,
			Clock.fixed(Instant.parse("2026-12-16T15:00:00Z"), ZoneOffset.UTC), new AssistantTextMasker(""))
			.searchWorklogs("TODAY", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"today\":\"2026-12-17\"", "\"from\":\"2026-12-17\"");
	}

	@Test
	@DisplayName("CUSTOM은 시작·종료 날짜를 그대로 조회한다")
	void customRange() {
		returnsLogs();

		tool().searchWorklogs("custom", "2026-11-20", "2026-12-10", null, context(new ToolCallCollector()));

		verify(worklogRepository).findByUserIdAndLogDateBetweenOrderByLogDateAsc(
			USER_ID, LocalDate.parse("2026-11-20"), LocalDate.parse("2026-12-10"));
	}

	@ParameterizedTest(name = "{0} ~ {1}")
	@CsvSource({
		"2026-12-17, 2026-12-10",
		"2026-12-01, 2027-01-01",
		"20261201, 2026-12-05",
		"2026-02-30, 2026-03-05"
	})
	@DisplayName("CUSTOM의 거꾸로 된 기간, 31일 초과, 잘못된 날짜는 조회하지 않고 INVALID_PERIOD를 돌려준다")
	void rejectsInvalidCustomRange(final String from, final String to) {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("CUSTOM", from, to, null, context(collector));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_PERIOD\"}");
		assertThat(collector.searched()).isFalse();
		verifyNoInteractions(worklogRepository);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "ALL", "TOMORROW"})
	@DisplayName("모르는 기간 종류는 조회하지 않고 INVALID_PERIOD를 돌려준다")
	void rejectsUnknownPeriod(final String period) {
		final String result = tool().searchWorklogs(period, null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_PERIOD\"}");
		verifyNoInteractions(worklogRepository);
	}

	@Test
	@DisplayName("찾을 말이 있으면 대소문자 구분 없이 그 말이 든 일지만 돌려준다")
	void filtersByKeyword() {
		returnsLogs(log(31L, "2026-12-15", "회의 준비와 API 설계"), log(32L, "2026-12-16", "DB 점검"));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("THIS_WEEK", null, null, "api", context(collector));

		assertThat(result).contains("\"id\":31", "\"query\":\"api\"").doesNotContain("\"id\":32");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(31L);
	}

	@Test
	@DisplayName("찾을 말이 비어 있으면 거르지 않고 기간 안의 일지를 모두 돌려준다")
	void blankQueryMeansNoFilter() {
		returnsLogs(log(31L, "2026-12-15", "회의"), log(32L, "2026-12-16", "DB 점검"));

		final String result = tool().searchWorklogs("THIS_WEEK", null, null, "  ", context(new ToolCallCollector()));

		assertThat(result).contains("\"id\":31", "\"id\":32").doesNotContain("\"query\"");
	}

	@Test
	@DisplayName("너무 긴 찾을 말은 조회하지 않고 INVALID_QUERY를 돌려준다")
	void rejectsTooLongQuery() {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("THIS_WEEK", null, null, "a".repeat(201), context(collector));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_QUERY\"}");
		assertThat(collector.searched()).isFalse();
		verifyNoInteractions(worklogRepository);
	}

	@Test
	@DisplayName("글이 비어 있는 일지는 돌려주지 않는다")
	void skipsBlankContent() {
		returnsLogs(log(31L, "2026-12-15", null), log(32L, "2026-12-16", "   "), log(33L, "2026-12-17", "작성함"));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("THIS_WEEK", null, null, null, context(collector));

		assertThat(result).contains("\"id\":33").doesNotContain("\"id\":31").doesNotContain("\"id\":32");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(33L);
	}

	@Test
	@DisplayName("글은 비어 있어도 업무 기록이 있는 날은 글 없이 돌려주고 출처도 남긴다")
	void returnsDayWithTaskRecordsButNoText() {
		returnsLogs(log(41L, "2026-12-17", null));
		when(worklogTaskService.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt()))
			.thenReturn(new WorklogTaskPage(List.of(taskRecord(7L, "로그인 API 구현", 60, 90, false)), false));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("TODAY", null, null, null, context(collector));

		assertThat(result).contains(
			"\"id\":41", "\"content\":\"\"", "\"textWritten\":false", "\"taskId\":7", "로그인 API 구현");
		assertThat(collector.sources()).extracting(AgentSource::type, AgentSource::sourceId)
			.containsExactly(tuple(AgentSourceType.WORKLOG, 41L));
	}

	@Test
	@DisplayName("글이 있는 일지에는 textWritten 표시를 붙이지 않는다")
	void writtenLogHasNoTextWrittenFlag() {
		returnsLogs(log(31L, "2026-12-16", "API 설계 문서 정리"));

		final String result = tool().searchWorklogs("YESTERDAY", null, null, null, context(new ToolCallCollector()));

		assertThat(result).doesNotContain("textWritten");
	}

	@Test
	@DisplayName("찾을 말이 있으면 글이 빈 일지는 업무 기록이 있어도 돌려주지 않는다")
	void keywordSkipsDayWithoutText() {
		returnsLogs(log(41L, "2026-12-17", null));
		when(worklogTaskService.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt()))
			.thenReturn(new WorklogTaskPage(List.of(taskRecord(7L, "로그인 API 구현", 60, 90, false)), false));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("TODAY", null, null, "API", context(collector));

		assertThat(result).doesNotContain("\"id\":41");
		assertThat(collector.sources()).isEmpty();
	}

	@Test
	@DisplayName("글이 빈 날의 업무 기록을 읽지 못하면 그 일지는 돌려주지 않는다")
	void skipsBlankDayWhenTaskRecordsFail() {
		returnsLogs(log(41L, "2026-12-17", null));
		when(worklogTaskService.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt()))
			.thenThrow(new CustomException(ErrorCode.WORKLOG_NOT_FOUND));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("TODAY", null, null, null, context(collector));

		assertThat(result).contains("\"items\":[]");
		assertThat(collector.sources()).isEmpty();
	}

	@Test
	@DisplayName("일지가 없으면 빈 목록을 돌려주고 조회는 했다고 표시한다")
	void emptyResult() {
		returnsLogs();
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("THIS_WEEK", null, null, null, context(collector));

		assertThat(result).contains("\"items\":[]");
		assertThat(collector.searched()).isTrue();
		assertThat(collector.sources()).isEmpty();
	}

	@Test
	@DisplayName("일지가 많으면 가장 최근 LIMIT건만 돌려주고 hasMore를 true로 한다")
	void keepsMostRecentLimit() {
		final Worklog[] logs = IntStream.rangeClosed(1, SearchWorklogsTool.LIMIT + 2)
			.mapToObj(day -> log((long) day, "2026-12-%02d".formatted(day), "일지 " + day))
			.toArray(Worklog[]::new);
		returnsLogs(logs);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("THIS_MONTH", null, null, null, context(collector));

		assertThat(result).contains("\"hasMore\":true").doesNotContain("\"id\":1,").doesNotContain("\"id\":2,");
		assertThat(collector.sources()).hasSize(SearchWorklogsTool.LIMIT);
		assertThat(collector.sources().get(0).sourceId()).isEqualTo(3L);
		assertThat(collector.sources().get(SearchWorklogsTool.LIMIT - 1).sourceId())
			.isEqualTo((long) SearchWorklogsTool.LIMIT + 2);
	}

	@Test
	@DisplayName("업무 기록을 읽지 못해도 일지 글은 돌려주고 읽지 못했다고 표시한다")
	void keepsWorklogWhenTaskRecordsFail() {
		returnsLogs(log(31L, "2026-12-16", "API 설계 문서 정리"));
		when(worklogTaskService.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt()))
			.thenThrow(new CustomException(ErrorCode.WORKLOG_NOT_FOUND));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool().searchWorklogs("YESTERDAY", null, null, null, context(collector));

		assertThat(result).contains("API 설계 문서 정리", "\"taskRecordsUnavailable\":true");
		assertThat(collector.sources()).hasSize(1);
	}

	@Test
	@DisplayName("업무 기록이 더 있으면 taskRecordsHasMore를 true로 한다")
	void marksMoreTaskRecords() {
		returnsLogs(log(31L, "2026-12-16", "API 설계 문서 정리"));
		when(worklogTaskService.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt()))
			.thenReturn(new WorklogTaskPage(List.of(taskRecord(7L, "구현", 10, 30, false)), true));

		final String result = tool().searchWorklogs("YESTERDAY", null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"taskRecordsHasMore\":true");
	}

	@Test
	@DisplayName("로그인 정보가 없으면 조회하지 않고 UNAUTHORIZED를 돌려준다")
	void rejectsMissingUser() {
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		final String result = tool().searchWorklogs("TODAY", null, null, null, noUser);

		assertThat(result).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(worklogRepository, worklogTaskService);
	}

	private SearchWorklogsTool tool() {
		return new SearchWorklogsTool(worklogRepository, worklogTaskService,
			Clock.fixed(NOW, ZoneOffset.UTC), new AssistantTextMasker(""));
	}

	private void returnsLogs(final Worklog... logs) {
		when(worklogRepository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(
			anyLong(), any(LocalDate.class), any(LocalDate.class))).thenReturn(List.of(logs));
	}

	private static Worklog log(final Long id, final String date, final String content) {
		final Worklog log = Worklog.create(USER_ID, LocalDate.parse(date), content);
		ReflectionTestUtils.setField(log, "id", id);
		return log;
	}

	private static WorklogTaskResult taskRecord(
		final Long taskId, final String content, final int progress, final int spentMinutes, final boolean completed
	) {
		return new WorklogTaskResult(100L + taskId, taskId, USER_ID, LocalDate.parse("2026-12-16"), content,
			progress, spentMinutes, completed, 0L);
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector));
	}
}
