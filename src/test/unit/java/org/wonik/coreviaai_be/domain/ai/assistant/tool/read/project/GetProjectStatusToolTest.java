package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.IssueLine;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.MilestoneLine;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.TaskLine;
import org.wonik.coreviaai_be.domain.management.report.service.WeeklyReportService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class GetProjectStatusToolTest {

	private static final Long USER_ID = 4L;
	private static final Long PROJECT_ID = 7L;
	private static final AuditActor ACTOR = new AuditActor(USER_ID, "127.0.0.1");
	/** 2026-12-17(목) 12:00 한국 시간. 이번 주는 12/14~12/20, 지난 주는 12/7~12/13이다. */
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

	private final WeeklyReportService weeklyReportService = mock(WeeklyReportService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final GetProjectStatusTool tool =
		new GetProjectStatusTool(weeklyReportService, projectDataGuard, Clock.fixed(NOW, ZoneOffset.UTC),
			new AssistantTextMasker(""));

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자. 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	@Test
	@DisplayName("서버가 센 진척률·단계·건수와 업무·마일스톤·이슈를 보내고, 보여 준 업무·마일스톤을 출처로 남긴다")
	void sendsStatusAndSources() {
		returnsReport(report(
			List.of(task(11L, "권한 체계 설계", 100, "DONE", "2026-12-15")),
			List.of(task(12L, "알림 템플릿 정의", 40, "IN_PROGRESS", "2026-12-18")),
			List.of(task(13L, "검색 결과 정렬 오류", 0, "TODO", "2026-12-23")),
			List.of(new MilestoneLine(21L, "1차 오픈", LocalDate.parse("2026-12-24"))),
			List.of(new IssueLine(31L, "검색 지연", "MAJOR", "OPEN")),
			"이번 주 요약입니다.", List.of("지연 2건의 일정을 조정해 주세요.")));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectStatus(PROJECT_ID, "THIS_WEEK", null, null, context(collector));

		verify(weeklyReportService).draft(USER_ID, PROJECT_ID, LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-20"), ACTOR);
		assertThat(result)
			.contains("\"projectId\":7", "\"today\":\"2026-12-17\"", "\"from\":\"2026-12-14\"", "\"to\":\"2026-12-20\"")
			.contains("\"progress\":46", "\"phaseName\":\"설계\"")
			.contains("\"doneThisWeek\":{\"total\":1,\"items\":[{\"id\":11,\"name\":\"권한 체계 설계\","
				+ "\"progress\":100,\"status\":\"DONE\",\"endDate\":\"2026-12-15\"}]}")
			.contains("\"inProgressThisWeek\":{\"total\":1", "\"nextWeek\":{\"total\":1")
			.contains("\"milestones\":{\"total\":1,\"items\":[{\"id\":21,\"name\":\"1차 오픈\",\"date\":\"2026-12-24\"}]}")
			.contains("\"issues\":{\"total\":1,\"items\":[{\"id\":31,\"title\":\"검색 지연\",\"severity\":\"MAJOR\",\"status\":\"OPEN\"}]}")
			.contains("\"riskCounts\":{\"delay\":2,\"bottleneck\":1,\"overload\":0}", "\"worklogCount\":3")
			.contains("\"draftText\":\"이번 주 요약입니다.\"", "\"requests\":[\"지연 2건의 일정을 조정해 주세요.\"]");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.TASK, 11L, "권한 체계 설계", null, LocalDate.parse("2026-12-15")),
			new AgentSource(AgentSourceType.TASK, 12L, "알림 템플릿 정의", null, LocalDate.parse("2026-12-18")),
			new AgentSource(AgentSourceType.TASK, 13L, "검색 결과 정렬 오류", null, LocalDate.parse("2026-12-23")),
			new AgentSource(AgentSourceType.MILESTONE, 21L, "1차 오픈", null, LocalDate.parse("2026-12-24")));
	}

	@Test
	@DisplayName("모델에 보내는 업무·마일스톤·이슈·초안·요청 문장에서 공정·담당자·고객 정보를 가리고, 출처 제목은 그대로 둔다")
	void masksTextSentToModel() {
		returnsReport(report(
			List.of(task(11L, "공정명: 가상공정", 100, "DONE", "2026-12-15")),
			List.of(),
			List.of(),
			List.of(new MilestoneLine(21L, "담당자: 가상이름", LocalDate.parse("2026-12-24"))),
			List.of(new IssueLine(31L, "고객사: 가상고객", "MAJOR", "OPEN")),
			"담당자: 가상이름", List.of("공정명: 가상공정 확인")));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectStatus(PROJECT_ID, "THIS_WEEK", null, null, context(collector));

		assertThat(result)
			.contains("공정명: ****", "담당자: ****", "고객사: ****")
			.doesNotContain("가상공정", "가상이름", "가상고객");
		assertThat(collector.sources()).first()
			.isEqualTo(new AgentSource(AgentSourceType.TASK, 11L, "공정명: 가상공정", null, LocalDate.parse("2026-12-15")));
	}

	@Test
	@DisplayName("'조회했음'을 표시하지 않는다(업무가 0건이어도 숫자로 답할 수 있게)")
	void doesNotMarkSearched() {
		returnsReport(report(List.of(), List.of(), List.of(), List.of(), List.of(), null, List.of()));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectStatus(PROJECT_ID, null, null, null, context(collector));

		assertThat(result).contains("\"doneThisWeek\":{\"total\":0,\"items\":[]}", "\"draftText\":null", "\"requests\":[]");
		assertThat(collector.searched()).isFalse();
		assertThat(collector.sources()).isEmpty();
	}

	@Test
	@DisplayName("항목은 목록마다 4건까지만 보내고 전체 건수를 total로 알리며, 출처도 보낸 것만 남긴다")
	void capsEachList() {
		final List<TaskLine> many = new ArrayList<>();
		for (long id = 1; id <= 6; id++) {
			many.add(task(id, "업무 " + id, 10, "IN_PROGRESS", "2026-12-18"));
		}
		returnsReport(report(many, List.of(), List.of(), List.of(), List.of(), null, List.of()));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectStatus(PROJECT_ID, null, null, null, context(collector));

		assertThat(result).contains("\"doneThisWeek\":{\"total\":6").contains("\"id\":4,").doesNotContain("\"id\":5,");
		assertThat(collector.sources()).hasSize(GetProjectStatusTool.LIST_LIMIT);
	}

	@Test
	@DisplayName("초안 문장은 800자, 요청 사항은 3건·100자까지만 보낸다")
	void capsDraftAndRequests() {
		returnsReport(report(List.of(), List.of(), List.of(), List.of(), List.of(), "가".repeat(1000),
			List.of("나".repeat(150), "둘", "셋", "넷")));

		final String result = tool.getProjectStatus(PROJECT_ID, null, null, null, context(new ToolCallCollector()));

		assertThat(result)
			.contains("가".repeat(GetProjectStatusTool.DRAFT_LENGTH))
			.doesNotContain("가".repeat(GetProjectStatusTool.DRAFT_LENGTH + 1))
			.contains("나".repeat(GetProjectStatusTool.REQUEST_LENGTH))
			.doesNotContain("나".repeat(GetProjectStatusTool.REQUEST_LENGTH + 1))
			.contains("\"둘\"", "\"셋\"")
			.doesNotContain("\"넷\"");
	}

	@Test
	@DisplayName("이름이 비어 있는 업무의 출처 제목은 '업무'로 대신한다")
	void fallsBackSourceTitle() {
		returnsReport(report(List.of(task(11L, " ", 0, "TODO", "2026-12-15")), List.of(), List.of(), List.of(), List.of(),
			null, List.of()));
		final ToolCallCollector collector = new ToolCallCollector();

		tool.getProjectStatus(PROJECT_ID, null, null, null, context(collector));

		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.TASK, 11L, "업무", null, LocalDate.parse("2026-12-15")));
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}~{2}")
	@CsvSource(delimiter = '|', value = {
		"THIS_WEEK|2026-12-14|2026-12-20",
		"LAST_WEEK|2026-12-07|2026-12-13",
		"THIS_MONTH|2026-12-01|2026-12-31",
		"LAST_MONTH|2026-11-01|2026-11-30",
		"this_week|2026-12-14|2026-12-20"
	})
	@DisplayName("기간 종류를 한국 날짜로 계산해 서비스에 넘긴다")
	void calculatesPeriods(final String period, final String from, final String to) {
		returnsReport(report(List.of(), List.of(), List.of(), List.of(), List.of(), null, List.of()));

		tool.getProjectStatus(PROJECT_ID, period, null, null, context(new ToolCallCollector()));

		verify(weeklyReportService).draft(USER_ID, PROJECT_ID, LocalDate.parse(from), LocalDate.parse(to), ACTOR);
	}

	@Test
	@DisplayName("기간을 비우면 이번 주로 본다")
	void defaultsToThisWeek() {
		returnsReport(report(List.of(), List.of(), List.of(), List.of(), List.of(), null, List.of()));

		tool.getProjectStatus(PROJECT_ID, " ", null, null, context(new ToolCallCollector()));

		verify(weeklyReportService).draft(USER_ID, PROJECT_ID, LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-20"), ACTOR);
	}

	@Test
	@DisplayName("CUSTOM은 시작·종료 날짜를 그대로 쓰고, 31일까지 받는다")
	void acceptsCustomRange() {
		returnsReport(report(List.of(), List.of(), List.of(), List.of(), List.of(), null, List.of()));

		tool.getProjectStatus(PROJECT_ID, "CUSTOM", "2026-12-01", "2026-12-31", context(new ToolCallCollector()));

		verify(weeklyReportService).draft(USER_ID, PROJECT_ID, LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), ACTOR);
	}

	@ParameterizedTest(name = "[{index}] {0} {1} {2}")
	@CsvSource(delimiter = '|', value = {
		"CUSTOM|2026-12-01|2027-01-01",
		"CUSTOM|2026-12-10|2026-12-01",
		"CUSTOM|2026-12-01|",
		"CUSTOM||2026-12-10",
		"CUSTOM|12/01|12/10",
		"CUSTOM|2026-02-30|2026-03-01",
		"NEXT_WEEK||",
		"ANY||"
	})
	@DisplayName("잘못된 기간이면 INVALID_PERIOD를 돌려주고 아무것도 조회하지 않는다")
	void rejectsInvalidPeriods(final String period, final String from, final String to) {
		final String result = tool.getProjectStatus(PROJECT_ID, period, from, to, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"INVALID_PERIOD\"}");
		verifyNoInteractions(weeklyReportService);
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', value = {
		"PROJECT_PM_ONLY|PM_ONLY",
		"PROJECT_NOT_FOUND|PROJECT_NOT_FOUND",
		"PROJECT_ARCHIVED_READ_ONLY|PROJECT_ARCHIVED",
		"WEEKLY_REPORT_RANGE_INVALID|INVALID_PERIOD",
		"AI_TIMEOUT|STATUS_UNAVAILABLE"
	})
	@DisplayName("서비스가 거절하면 원문 메시지 대신 모델이 다음 행동을 고를 수 있는 코드만 보낸다")
	void mapsServiceErrors(final ErrorCode code, final String expected) {
		when(weeklyReportService.draft(anyLong(), anyLong(), any(LocalDate.class), any(LocalDate.class), any(AuditActor.class)))
			.thenThrow(new CustomException(code));

		final String result = tool.getProjectStatus(PROJECT_ID, null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"" + expected + "\"}");
	}

	@Test
	@DisplayName("시스템 관리자는 프로젝트 데이터 권한이 없다는 코드를 받고 서비스를 부르지 않는다")
	void blocksSystemAdmin() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);

		final String result = tool.getProjectStatus(PROJECT_ID, null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		verifyNoInteractions(weeklyReportService);
	}

	@Test
	@DisplayName("질문자나 행위자 정보가 없으면 UNAUTHORIZED를 돌려주고 아무것도 조회하지 않는다")
	void requiresUserAndActor() {
		final ToolContext noUser = new ToolContext(Map.of(
			ToolContextKeys.ACTOR, ACTOR,
			ToolContextKeys.COLLECTOR, new ToolCallCollector()));
		final ToolContext noActor = new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		assertThat(tool.getProjectStatus(PROJECT_ID, null, null, null, noUser)).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		assertThat(tool.getProjectStatus(PROJECT_ID, null, null, null, noActor)).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(weeklyReportService, projectDataGuard);
	}

	@Test
	@DisplayName("프로젝트 ID가 없거나 0이면 화면의 프로젝트를 쓰고, 화면에도 없으면 PROJECT_REQUIRED를 돌려준다")
	void usesScreenProject() {
		returnsReport(report(List.of(), List.of(), List.of(), List.of(), List.of(), null, List.of()));

		tool.getProjectStatus(0L, null, null, null, contextOnProject(new ToolCallCollector(), 9L));

		verify(weeklyReportService).draft(USER_ID, 9L, LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-20"), ACTOR);
		assertThat(tool.getProjectStatus(null, null, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
	}

	private void returnsReport(final WeeklyReportResponse response) {
		when(weeklyReportService.draft(anyLong(), anyLong(), any(LocalDate.class), any(LocalDate.class), any(AuditActor.class)))
			.thenReturn(response);
	}

	private static WeeklyReportResponse report(
		final List<TaskLine> done,
		final List<TaskLine> inProgress,
		final List<TaskLine> nextWeek,
		final List<MilestoneLine> milestones,
		final List<IssueLine> issues,
		final String draftText,
		final List<String> requests
	) {
		return new WeeklyReportResponse(LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-20"), 46, "설계",
			done, inProgress, nextWeek, milestones, issues, 2, 1, 0, 3, draftText, requests);
	}

	private static TaskLine task(final long id, final String name, final int progress, final String status, final String endDate) {
		return new TaskLine(id, name, progress, status, LocalDate.parse(endDate));
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.ACTOR, ACTOR,
			ToolContextKeys.COLLECTOR, collector));
	}

	private static ToolContext contextOnProject(final ToolCallCollector collector, final Long projectId) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.ACTOR, ACTOR,
			ToolContextKeys.COLLECTOR, collector,
			ToolContextKeys.PROJECT_ID, projectId));
	}
}
