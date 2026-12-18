package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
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
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.personal.todo.service.TodoFeedService;
import org.wonik.coreviaai_be.domain.personal.todo.service.result.TodoItem;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.service.WbsTaskService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTreeNode;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;

class SearchTasksToolTest {

	private static final Long USER_ID = 4L;
	private static final Long OTHER_ID = 8L;
	private static final Long PROJECT_ID = 7L;
	/** 2026-12-17(목) 12:00 KST. */
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

	private final TodoFeedService todoFeedService = mock(TodoFeedService.class);
	private final WbsTaskService wbsTaskService = mock(WbsTaskService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자(USER·EXECUTIVE). 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	// ===== 내 할 일(MY) =====

	@Test
	@DisplayName("내 업무 목록에서도 제목의 공정 정보를 가린다")
	void masksTaskTitle() {
		returnsFeed(List.of(assignedTask(120L, "공정명: 가상공정", "2026-12-16", true, "IN_PROGRESS")), false);

		final String result = tool(NOW).searchTasks(null, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("공정명: ****").doesNotContain("가상공정");
	}

	@Test
	@DisplayName("MY는 할 일 화면과 같은 서비스로 개인 할 일과 내 업무를 종류별 출처와 함께 돌려주고, 승인 요청·프로젝트 이름은 보내지 않는다")
	void myListsTodosAndTasksWithSources() {
		returnsFeed(List.of(
			todo(11L, "보고서 정리", "2026-12-17", false),
			assignedTask(120L, "권한 설계", "2026-12-16", true, "IN_PROGRESS"),
			approval(900L, "설계서 검토 요청")), false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks(null, null, null, null, null, context(collector));

		verify(todoFeedService).findPage(USER_ID, false, SearchTasksTool.FEED_SIZE, SearchTasksTool.DUE_SOON_DAYS, null);
		verifyNoInteractions(wbsTaskService, projectDataGuard);
		assertThat(result)
			.contains("\"scope\":\"MY\"", "\"today\":\"2026-12-17\"", "\"weekday\":\"THURSDAY\"", "\"due\":\"ANY\"")
			.contains("\"kind\":\"PERSONAL_TODO\",\"id\":11,\"title\":\"보고서 정리\",\"due\":\"2026-12-17\",\"overdue\":false")
			.contains("\"kind\":\"TASK\",\"id\":120,\"title\":\"권한 설계\",\"due\":\"2026-12-16\",\"overdue\":true,"
				+ "\"status\":\"IN_PROGRESS\",\"projectId\":7")
			.contains("\"hasMore\":false", "\"complete\":true", "\"approvalRequestsIncluded\":false")
			.doesNotContain("설계서 검토 요청", "포털 고도화");
		assertThat(collector.searched()).isTrue();
		assertThat(collector.sources()).extracting(AgentSource::type, AgentSource::sourceId, AgentSource::date)
			.containsExactly(
				tuple(AgentSourceType.PERSONAL_TODO, 11L, LocalDate.of(2026, 12, 17)),
				tuple(AgentSourceType.TASK, 120L, LocalDate.of(2026, 12, 16)));
	}

	@Test
	@DisplayName("이번 주 마감은 한국 날짜 월~일 안에 마감일이 있는 항목만이고, 마감일이 없으면 빠진다")
	void myDueWindowUsesKoreanWeek() {
		returnsFeed(List.of(
			todo(1L, "지난주 일", "2026-12-13", true),
			todo(2L, "월요일 일", "2026-12-14", true),
			todo(3L, "일요일 일", "2026-12-20", false),
			todo(4L, "다음 주 일", "2026-12-21", false),
			todo(5L, "마감 없음", null, false)), false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks("MY", "this_week", null, null, null, context(collector));

		assertThat(result).contains("\"due\":\"THIS_WEEK\"", "\"dueFrom\":\"2026-12-14\"", "\"dueTo\":\"2026-12-20\"");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(2L, 3L);
	}

	@Test
	@DisplayName("지연은 할 일 목록이 정한 지연 여부(마감 경과·미완료)로 거른다")
	void myOverdueUsesFeedFlag() {
		returnsFeed(List.of(
			todo(1L, "지연 할 일", "2026-12-15", true),
			assignedTask(120L, "권한 설계", "2026-12-16", true, "IN_PROGRESS"),
			todo(2L, "오늘 할 일", "2026-12-17", false)), false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks(null, "OVERDUE", null, null, null, context(collector));

		assertThat(result).contains("\"due\":\"OVERDUE\"").doesNotContain("dueFrom", "오늘 할 일");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(1L, 120L);
	}

	@Test
	@DisplayName("할 일이 한 번에 읽는 수보다 많으면 일부만 본 것이므로 complete=false, hasMore=true로 알린다")
	void myReportsPartialWhenFeedHasMore() {
		returnsFeed(List.of(todo(1L, "할 일", "2026-12-18", false)), true);

		final String result = tool(NOW).searchTasks(null, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"hasMore\":true", "\"complete\":false");
	}

	@Test
	@DisplayName("조건에 맞는 항목이 15건을 넘으면 15건만 보내고 hasMore=true로 알린다")
	void myCutsAtLimit() {
		returnsFeed(IntStream.rangeClosed(1, SearchTasksTool.LIMIT + 1)
			.mapToObj(i -> todo((long) i, "할 일 " + i, "2026-12-18", false)).toList(), false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks(null, null, null, null, null, context(collector));

		assertThat(result.split("\"kind\":", -1)).hasSize(SearchTasksTool.LIMIT + 1);
		assertThat(result).contains("\"hasMore\":true", "\"complete\":true");
		assertThat(collector.sources()).hasSize(SearchTasksTool.LIMIT);
	}

	@Test
	@DisplayName("MY는 미완료만 담으므로 OPEN이 아닌 상태 조건은 조회 없이 거절하고, OPEN과 mineOnly는 받아 준다")
	void myRejectsProjectOnlyStatus() {
		final String done = tool(NOW).searchTasks("MY", null, "DONE", null, null, context(new ToolCallCollector()));

		assertThat(done).isEqualTo("{\"error\":\"PROJECT_ONLY_FILTER\"}");
		verifyNoInteractions(todoFeedService);

		returnsFeed(List.of(), false);
		tool(NOW).searchTasks("MY", null, " open ", true, null, context(new ToolCallCollector()));

		verify(todoFeedService).findPage(USER_ID, false, SearchTasksTool.FEED_SIZE, SearchTasksTool.DUE_SOON_DAYS, null);
	}

	@Test
	@DisplayName("할 일 서비스 오류는 원문 없이 TASKS_UNAVAILABLE만 돌려준다")
	void myHidesServiceError() {
		when(todoFeedService.findPage(anyLong(), anyBoolean(), anyInt(), anyInt(), any()))
			.thenThrow(new CustomException(ErrorCode.USER_NOT_FOUND));

		final String result = tool(NOW).searchTasks(null, null, null, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"TASKS_UNAVAILABLE\"}");
	}

	@Test
	@DisplayName("UTC로는 전날이어도 한국 날짜로 오늘을 정한다(오늘 마감 조건)")
	void todayFollowsKoreanMidnight() {
		returnsFeed(List.of(
			todo(1L, "17일 할 일", "2026-12-17", false),
			todo(2L, "16일 할 일", "2026-12-16", true)), false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(Instant.parse("2026-12-16T15:00:00Z"))
			.searchTasks(null, "TODAY", null, null, null, context(collector));

		assertThat(result).contains("\"today\":\"2026-12-17\"", "\"weekday\":\"THURSDAY\"");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(1L);
	}

	// ===== 프로젝트 WBS(PROJECT) =====

	@Test
	@DisplayName("PROJECT는 화면 프로젝트의 미완료 업무를 마감일 순(마감 없음은 끝)으로 돌려주고, 상위 업무 상태는 하위업무로 정한다")
	void projectListsOpenTasksByDue() {
		final WbsTask parent = task(201L, "설계", "2026-12-20", WbsTaskStatus.TODO, 40, USER_ID);
		final WbsTask screen = subtask(parent, 202L, "화면 설계", "2026-12-15", WbsTaskStatus.DONE, 100, OTHER_ID);
		final WbsTask database = subtask(parent, 203L, "DB 설계", "2026-12-19", WbsTaskStatus.IN_PROGRESS, 50, USER_ID);
		final WbsTask finished = task(204L, "요구 정리", "2026-12-10", WbsTaskStatus.DONE, 100);
		final WbsTask undated = task(205L, "테스트 계획", null, WbsTaskStatus.TODO, 0);
		returnsTree(List.of(node(parent, node(screen), node(database)), node(finished), node(undated)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks("PROJECT", null, null, null, null, contextOnProject(collector, PROJECT_ID));

		verify(wbsTaskService).findTree(USER_ID, PROJECT_ID);
		verifyNoInteractions(todoFeedService);
		assertThat(result)
			.contains("\"scope\":\"PROJECT\"", "\"projectId\":7", "\"status\":\"OPEN\"", "\"mineOnly\":false")
			.contains("\"matched\":3", "\"hasMore\":false", "\"complete\":true")
			.contains("\"id\":201,\"title\":\"설계\",\"subtask\":false,\"start\":\"2026-12-01\",\"due\":\"2026-12-20\","
				+ "\"status\":\"IN_PROGRESS\",\"progress\":40,\"overdue\":false,\"assignedToMe\":true")
			.contains("\"id\":203,\"title\":\"DB 설계\",\"subtask\":true,\"start\":\"2026-12-01\",\"due\":\"2026-12-19\","
				+ "\"status\":\"IN_PROGRESS\",\"progress\":50,\"overdue\":false,\"assignedToMe\":true")
			.doesNotContain("화면 설계", "요구 정리");
		assertThat(collector.searched()).isTrue();
		assertThat(collector.sources()).extracting(AgentSource::type, AgentSource::sourceId)
			.containsExactly(
				tuple(AgentSourceType.TASK, 203L),
				tuple(AgentSourceType.TASK, 201L),
				tuple(AgentSourceType.TASK, 205L));
	}

	@Test
	@DisplayName("지연은 마감일이 오늘보다 앞서고 실제로 미완료인 업무만이다(하위업무가 모두 끝난 상위 업무는 지연이 아니다)")
	void projectOverdueUsesEffectiveStatus() {
		final WbsTask late = task(301L, "지연 업무", "2026-12-16", WbsTaskStatus.IN_PROGRESS, 30);
		final WbsTask done = task(302L, "끝난 업무", "2026-12-16", WbsTaskStatus.DONE, 100);
		final WbsTask dueToday = task(303L, "오늘 마감", "2026-12-17", WbsTaskStatus.TODO, 0);
		final WbsTask parent = task(304L, "하위 완료", "2026-12-15", WbsTaskStatus.TODO, 100);
		final WbsTask child = subtask(parent, 305L, "마무리", "2026-12-15", WbsTaskStatus.DONE, 100);
		returnsTree(List.of(node(late), node(done), node(dueToday), node(parent, node(child))));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW)
			.searchTasks("PROJECT", "OVERDUE", "ALL", null, PROJECT_ID, context(collector));

		assertThat(result).contains("\"matched\":1", "\"id\":301", "\"overdue\":true");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(301L);
	}

	@Test
	@DisplayName("상태 조건과 mineOnly를 함께 쓰면 그 상태의 내 담당 업무만 돌려준다")
	void projectFiltersStatusAndMine() {
		returnsTree(List.of(
			node(task(401L, "내 검토", "2026-12-18", WbsTaskStatus.REVIEW, 90, USER_ID)),
			node(task(402L, "남의 검토", "2026-12-18", WbsTaskStatus.REVIEW, 90, OTHER_ID)),
			node(task(403L, "내 진행", "2026-12-18", WbsTaskStatus.IN_PROGRESS, 50, USER_ID))));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks("PROJECT", null, "review", true, PROJECT_ID, context(collector));

		assertThat(result).contains("\"status\":\"REVIEW\"", "\"mineOnly\":true", "\"matched\":1");
		assertThat(collector.sources()).extracting(AgentSource::sourceId).containsExactly(401L);
	}

	@Test
	@DisplayName("모델이 준 projectId가 화면 프로젝트보다 우선하고, scope는 대소문자와 공백을 무시한다")
	void explicitProjectIdWins() {
		returnsTree(List.of());

		tool(NOW).searchTasks(" project ", null, null, null, 9L, contextOnProject(new ToolCallCollector(), PROJECT_ID));

		verify(wbsTaskService).findTree(USER_ID, 9L);
	}

	@Test
	@DisplayName("모델이 projectId를 0으로 보내면 지정하지 않은 것으로 보고 현재 화면의 프로젝트를 쓴다")
	void zeroProjectIdUsesScreenProject() {
		returnsTree(List.of());

		tool(NOW).searchTasks("PROJECT", null, null, null, 0L, contextOnProject(new ToolCallCollector(), PROJECT_ID));

		verify(wbsTaskService).findTree(USER_ID, PROJECT_ID);
	}

	@Test
	@DisplayName("시스템 관리자는 프로젝트 API처럼 PROJECT 조회가 막히고, 프로젝트를 되묻지 않고 바로 거절한다")
	void blocksSystemAdminFromProject() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String onProjectScreen = tool(NOW)
			.searchTasks("PROJECT", null, null, null, null, contextOnProject(collector, PROJECT_ID));
		final String withoutProject = tool(NOW).searchTasks("PROJECT", null, null, null, null, context(collector));

		assertThat(onProjectScreen).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		assertThat(withoutProject).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		assertThat(collector.searched()).isFalse();
		verifyNoInteractions(wbsTaskService, todoFeedService);
	}

	@Test
	@DisplayName("시스템 역할을 확인하지 못하면 원문 없이 TASKS_UNAVAILABLE을 돌려주고 조회하지 않는다")
	void guardFailureHidesMessage() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenThrow(new CustomException(ErrorCode.USER_NOT_FOUND));

		final String result = tool(NOW).searchTasks("PROJECT", null, null, null, PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"TASKS_UNAVAILABLE\"}");
		verifyNoInteractions(wbsTaskService);
	}

	@Test
	@DisplayName("어느 프로젝트인지 알 수 없으면 조회하지 않고 PROJECT_REQUIRED를 돌려준다")
	void requiresProject() {
		final String noProject = tool(NOW).searchTasks("PROJECT", null, null, null, null, context(new ToolCallCollector()));
		final String zeroProject = tool(NOW).searchTasks("PROJECT", null, null, null, 0L, context(new ToolCallCollector()));

		assertThat(noProject).isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
		assertThat(zeroProject).isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
		verifyNoInteractions(wbsTaskService);
	}

	@ParameterizedTest(name = "{0} → {1}")
	@CsvSource({
		"FEATURE_DISABLED, PROJECT_TASKS_DISABLED",
		"PROJECT_NOT_FOUND, PROJECT_NOT_FOUND",
		"USER_NOT_FOUND, TASKS_UNAVAILABLE"
	})
	@DisplayName("프로젝트 WBS 서비스 오류는 원문 없이 다음 행동을 고를 수 있는 코드로 바꾼다")
	void mapsProjectErrors(final ErrorCode thrown, final String expected) {
		when(wbsTaskService.findTree(anyLong(), anyLong())).thenThrow(new CustomException(thrown));

		final String result = tool(NOW).searchTasks("PROJECT", null, null, null, PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"" + expected + "\"}");
	}

	@Test
	@DisplayName("프로젝트 업무가 15건을 넘으면 15건만 보내고, 조건에 맞는 전체 수(matched)와 hasMore=true를 알린다")
	void projectCutsAtLimit() {
		returnsTree(IntStream.rangeClosed(1, SearchTasksTool.LIMIT + 1)
			.mapToObj(i -> node(task((long) i, "업무 " + i, "2026-12-18", WbsTaskStatus.TODO, 0))).toList());
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks("PROJECT", null, null, null, PROJECT_ID, context(collector));

		assertThat(result.split("\"kind\":", -1)).hasSize(SearchTasksTool.LIMIT + 1);
		assertThat(result).contains("\"matched\":16", "\"hasMore\":true");
		assertThat(collector.sources()).hasSize(SearchTasksTool.LIMIT);
	}

	// ===== 공통 =====

	@ParameterizedTest(name = "scope={0}, due={1}, status={2} → {3}")
	@CsvSource(nullValues = "NULL", value = {
		"TEAM, NULL, NULL, INVALID_SCOPE",
		"MY, YESTERDAY, NULL, INVALID_DUE",
		"PROJECT, NULL, BLOCKED, INVALID_STATUS"
	})
	@DisplayName("잘못된 범위·마감·상태 값은 조회 없이 거절한다")
	void rejectsInvalidInputsWithoutQuery(final String scope, final String due, final String status, final String expected) {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool(NOW).searchTasks(scope, due, status, null, PROJECT_ID, context(collector));

		assertThat(result).isEqualTo("{\"error\":\"" + expected + "\"}");
		assertThat(collector.searched()).isFalse();
		verifyNoInteractions(todoFeedService, wbsTaskService, projectDataGuard);
	}

	@Test
	@DisplayName("로그인 정보가 없으면 조회하지 않고 UNAUTHORIZED를 돌려준다")
	void rejectsWithoutUser() {
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		final String result = tool(NOW).searchTasks(null, null, null, null, null, noUser);

		assertThat(result).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(todoFeedService, wbsTaskService);
	}

	// ===== 도우미 =====

	private SearchTasksTool tool(final Instant now) {
		return new SearchTasksTool(todoFeedService, wbsTaskService, projectDataGuard, Clock.fixed(now, ZoneOffset.UTC),
			new AssistantTextMasker(""));
	}

	private void returnsFeed(final List<TodoItem> items, final boolean hasNext) {
		when(todoFeedService.findPage(anyLong(), anyBoolean(), anyInt(), anyInt(), any()))
			.thenReturn(new CursorPage<>(items, hasNext ? "next" : null, hasNext));
	}

	private void returnsTree(final List<WbsTreeNode> tree) {
		when(wbsTaskService.findTree(anyLong(), anyLong())).thenReturn(tree);
	}

	private static TodoItem todo(final Long id, final String title, final String due, final boolean overdue) {
		return new TodoItem(id, "PERSONAL", title, date(due), false, null, null, null, null, 0, overdue, null);
	}

	private static TodoItem assignedTask(final Long id, final String title, final String due, final boolean overdue,
		final String status) {
		return new TodoItem(id, "TASK", title, date(due), false, null, PROJECT_ID, status, "포털 고도화", 0, overdue, null);
	}

	private static TodoItem approval(final Long id, final String title) {
		return new TodoItem(id, "DELIVERABLE_APPROVAL", title, null, false, null, PROJECT_ID, null, null, 4, false, 55L);
	}

	private static WbsTask task(final Long id, final String name, final String end, final WbsTaskStatus status,
		final int progress, final Long... assignees) {
		final WbsTask task = WbsTask.task(PROJECT_ID, 1, details(name, end, assignees), WbsItemSource.MANUAL, 1L);
		return prepared(task, id, status, progress);
	}

	private static WbsTask subtask(final WbsTask parent, final Long id, final String name, final String end,
		final WbsTaskStatus status, final int progress, final Long... assignees) {
		final WbsTask task = WbsTask.subtask(parent, 1, details(name, end, assignees), WbsItemSource.MANUAL, 1L);
		return prepared(task, id, status, progress);
	}

	private static TaskDetails details(final String name, final String end, final Long... assignees) {
		return new TaskDetails(name, null, Set.of(assignees), LocalDate.parse("2026-12-01"), date(end), null);
	}

	/** 저장된 업무처럼 ID·상태·진척률을 채운다(상태·진척률 변경 규칙은 이 도구의 검사 대상이 아니다). */
	private static WbsTask prepared(final WbsTask task, final Long id, final WbsTaskStatus status, final int progress) {
		ReflectionTestUtils.setField(task, "id", id);
		ReflectionTestUtils.setField(task, "status", status);
		ReflectionTestUtils.setField(task, "progress", progress);
		return task;
	}

	private static WbsTreeNode node(final WbsTask task, final WbsTreeNode... subtasks) {
		return new WbsTreeNode(task, Map.of(), List.of(subtasks));
	}

	private static LocalDate date(final String value) {
		return value == null ? null : LocalDate.parse(value);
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
