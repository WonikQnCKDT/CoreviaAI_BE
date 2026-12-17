package org.wonik.coreviaai_be.domain.ai.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.domain.chat.service.ChatPromptBuilder;
import org.wonik.aiserver.llm.AiFastModelProperties;
import org.wonik.aiserver.llm.AiGovernanceProperties;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.GovernedChatModel;
import org.wonik.aiserver.llm.PromptGovernance;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentPageContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentResult;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.AuditingToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.GuardedToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.config.AssistantToolSet;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.calendar.SearchCalendarTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.knowledge.SearchKnowledgeTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note.SearchNotesTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.SearchProjectsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.task.SearchTasksTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.worklog.SearchWorklogsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.write.note.ProposeNoteDraftTool;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeEvidenceFinder;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.ProjectCalendarService;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.result.ProjectCalendarItem;
import org.wonik.coreviaai_be.domain.personal.schedule.service.CalendarService;
import org.wonik.coreviaai_be.domain.personal.schedule.service.result.CalendarItem;
import org.wonik.coreviaai_be.domain.personal.schedule.service.result.CalendarPage;
import org.wonik.coreviaai_be.domain.personal.todo.service.TodoFeedService;
import org.wonik.coreviaai_be.domain.personal.todo.service.result.TodoItem;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.service.WbsTaskService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTreeNode;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.time.Sleeper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 챗봇이 자연어 질문을 듣고 일정·업무 도구와 조건을 제대로 고르는지 실제 LLM으로 재는 수동 평가(SCRUM-204).
 * <p>
 * 운영과 같은 시스템 지시(ChatPromptBuilder), 같은 도구 7개와 가드(GuardedToolCallback), 같은 Agent 서비스를 쓰고,
 * 도구 뒤의 업무 서비스만 가짜 데이터로 바꾼다(DB 없음). 모델이 부른 도구 이름과 인자를 기록해 질문별 정답과 비교한다.
 * 오늘은 2026-12-17(목, 한국 시간)로 고정한다. 날짜를 묻는 질문은 그 날짜가 들어간 기간이면 정답으로 본다.
 * AI_LLM_API_KEY가 없으면 건너뛴다. 필요한 환경변수: AI_LLM_BASE_URL, AI_LLM_MODEL, AI_LLM_API_KEY.
 * 목표: 12개 중 80% 이상 정답.
 */
@EnabledIfEnvironmentVariable(named = "AI_LLM_API_KEY", matches = ".+")
class AssistantToolIntentEvalLiveTest {

	private static final double TARGET_SCORE = 0.8;
	private static final Long USER_ID = 4L;
	private static final Long OTHER_ID = 8L;
	private static final Long PROJECT_ID = 7L;
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");
	private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);
	private static final AuditActor ACTOR = new AuditActor(USER_ID, "127.0.0.1");
	private static final String CALENDAR = AgentToolNames.SEARCH_CALENDAR;
	private static final String TASKS = AgentToolNames.SEARCH_TASKS;
	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** 질문 하나와 정답. tool이 null이면 일정·업무 도구를 부르지 않아야 정답이다. */
	private record IntentCase(String id, String question, Long projectId, String tool, String expected,
		Predicate<JsonNode> args) {
	}

	/** 모델이 부른 도구 이름과 인자(JSON 원문). */
	private record Call(String name, String input) {
	}

	@Test
	@DisplayName("[수동] 자연어 질문 12개로 일정·업무 도구와 조건 선택 정확도를 잰다")
	void evaluatesToolIntent() {
		final List<Call> calls = new CopyOnWriteArrayList<>();
		final ToolCallingAiAgentService service = service(calls);
		final List<IntentCase> cases = cases();
		int passed = 0;
		for (final IntentCase intentCase : cases) {
			calls.clear();
			final long start = System.nanoTime();
			String outcome;
			try {
				final AgentResult result = service.answer(ACTOR, request(intentCase), null);
				outcome = result.outcome() + " | " + shorten(result.answer());
			} catch (RuntimeException exception) {
				outcome = "오류 " + describe(exception);
			}
			final long millis = (System.nanoTime() - start) / 1_000_000;
			final List<Call> made = List.copyOf(calls);
			final boolean ok = judge(intentCase, made);
			if (ok) {
				passed++;
			}
			System.out.println("[EVAL] " + intentCase.id() + " " + intentCase.question() + " => "
				+ (ok ? "PASS" : "FAIL") + " | " + millis + "ms");
			System.out.println("[EVAL]    정답 | "
				+ (intentCase.tool() == null ? "" : intentCase.tool() + " · ") + intentCase.expected());
			if (made.isEmpty()) {
				System.out.println("[EVAL]    호출 | (도구 안 부름)");
			}
			made.forEach(call -> System.out.println("[EVAL]    호출 | " + call.name() + " " + call.input()));
			System.out.println("[EVAL]    결과 | " + outcome);
		}
		final double score = (double) passed / cases.size();
		System.out.println("[EVAL] ===== 결과 =====");
		System.out.println("[EVAL] 정답 = " + passed + "/" + cases.size()
			+ " (" + String.format("%.2f", score) + ", 목표 " + TARGET_SCORE + ")");
		assertThat(score).isGreaterThanOrEqualTo(TARGET_SCORE);
	}

	private static List<IntentCase> cases() {
		return List.of(
			new IntentCase("C01", "이번 주 내 일정 알려줘", null, CALENDAR, "MY · 12/14~12/20",
				my().and(rangeIs("2026-12-14", "2026-12-20"))),
			new IntentCase("C02", "내일 뭐 있어?", null, CALENDAR, "MY · 12/18",
				my().and(rangeIs("2026-12-18", "2026-12-18"))),
			new IntentCase("C03", "12월 24일에 회의 있어?", null, CALENDAR, "MY · 12/24가 들어간 기간",
				my().and(rangeHas("2026-12-24"))),
			new IntentCase("C04", "다음 주 화요일 일정 알려줘", null, CALENDAR, "MY · 12/22가 들어간 기간",
				my().and(rangeHas("2026-12-22"))),
			new IntentCase("C05", "이 프로젝트 다음 주 일정 알려줘", PROJECT_ID, CALENDAR, "PROJECT · 12/21~12/27",
				project().and(rangeIs("2026-12-21", "2026-12-27"))),
			new IntentCase("C06", "내가 맡은 지연 업무 뭐야?", null, TASKS, "MY · OVERDUE",
				my().and(dueIs("OVERDUE"))),
			new IntentCase("C07", "이번 주 마감인 내 할 일 알려줘", null, TASKS, "MY · THIS_WEEK",
				my().and(dueIs("THIS_WEEK"))),
			new IntentCase("C08", "이 프로젝트에서 지연된 업무 있어?", PROJECT_ID, TASKS, "PROJECT · OVERDUE",
				project().and(dueIs("OVERDUE"))),
			new IntentCase("C09", "이 프로젝트 검토 중인 업무 알려줘", PROJECT_ID, TASKS, "PROJECT · REVIEW",
				project().and(statusIs("REVIEW"))),
			new IntentCase("C10", "이 프로젝트에서 내 업무 진척률 어때?", PROJECT_ID, TASKS, "PROJECT · mineOnly",
				project().and(mineOnly())),
			new IntentCase("C11", "안녕?", null, null, "일정·업무 도구 안 부름", args -> true),
			new IntentCase("C12", "휴가 규정 알려줘", null, null, "일정·업무 도구 안 부름", args -> true));
	}

	private static boolean judge(final IntentCase intentCase, final List<Call> made) {
		if (intentCase.tool() == null) {
			return made.stream().noneMatch(call -> CALENDAR.equals(call.name()) || TASKS.equals(call.name()));
		}
		return made.stream().anyMatch(call -> intentCase.tool().equals(call.name())
			&& intentCase.args().test(parse(call.input())));
	}

	// ===== 정답 조건 =====

	private static Predicate<JsonNode> my() {
		return args -> Set.of("", "MY").contains(text(args, "scope"));
	}

	/** 화면 프로젝트를 그대로 쓰거나(projectId 비움) 같은 프로젝트를 직접 지정하면 정답이다. */
	private static Predicate<JsonNode> project() {
		return args -> "PROJECT".equals(text(args, "scope"))
			&& Set.of("", String.valueOf(PROJECT_ID)).contains(raw(args, "projectId"));
	}

	private static Predicate<JsonNode> rangeIs(final String from, final String to) {
		return args -> {
			final LocalDate[] range = range(args);
			return range != null && range[0].equals(LocalDate.parse(from)) && range[1].equals(LocalDate.parse(to));
		};
	}

	private static Predicate<JsonNode> rangeHas(final String day) {
		return args -> {
			final LocalDate[] range = range(args);
			final LocalDate date = LocalDate.parse(day);
			return range != null && !date.isBefore(range[0]) && !date.isAfter(range[1]);
		};
	}

	private static Predicate<JsonNode> dueIs(final String due) {
		return args -> due.equals(text(args, "due").isEmpty() ? "ANY" : text(args, "due"));
	}

	private static Predicate<JsonNode> statusIs(final String status) {
		return args -> status.equals(text(args, "status").isEmpty() ? "OPEN" : text(args, "status"));
	}

	private static Predicate<JsonNode> mineOnly() {
		return args -> {
			final JsonNode value = args.get("mineOnly");
			return value != null && (value.isBoolean() ? value.asBoolean() : "TRUE".equals(text(args, "mineOnly")));
		};
	}

	/** 일정 도구 인자로 서버가 계산할 기간(한국 날짜, 양끝 포함). 계산할 수 없으면 null. */
	private static LocalDate[] range(final JsonNode args) {
		return switch (text(args, "period")) {
			case "TODAY" -> new LocalDate[] {TODAY, TODAY};
			case "TOMORROW" -> new LocalDate[] {TODAY.plusDays(1), TODAY.plusDays(1)};
			case "THIS_WEEK" -> week(TODAY);
			case "NEXT_WEEK" -> week(TODAY.plusWeeks(1));
			case "THIS_MONTH" -> new LocalDate[] {TODAY.withDayOfMonth(1), TODAY.with(TemporalAdjusters.lastDayOfMonth())};
			case "CUSTOM" -> custom(args);
			default -> null;
		};
	}

	private static LocalDate[] week(final LocalDate day) {
		final LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		return new LocalDate[] {monday, monday.plusDays(6)};
	}

	private static LocalDate[] custom(final JsonNode args) {
		try {
			return new LocalDate[] {LocalDate.parse(raw(args, "from")), LocalDate.parse(raw(args, "to"))};
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private static String raw(final JsonNode args, final String field) {
		final JsonNode value = args.get(field);
		return value == null || value.isNull() ? "" : value.asString().strip();
	}

	private static String text(final JsonNode args, final String field) {
		return raw(args, field).toUpperCase(Locale.ROOT);
	}

	private static JsonNode parse(final String input) {
		try {
			final JsonNode node = JSON.readTree(input == null || input.isBlank() ? "{}" : input);
			return node == null ? JSON.createObjectNode() : node;
		} catch (RuntimeException exception) {
			return JSON.createObjectNode();
		}
	}

	// ===== 운영과 같은 Agent 구성 =====

	private static ToolCallingAiAgentService service(final List<Call> calls) {
		final AiLlmProperties properties = properties();
		final OpenAiChatModel openAi = OpenAiChatModel.builder()
			.options(OpenAiChatOptions.builder()
				.baseUrl(properties.baseUrl())
				.apiKey(properties.apiKey())
				.model(properties.model())
				.timeout(properties.readTimeout())
				.maxRetries(0)
				.build())
			.build();
		final GovernedChatModel[] self = new GovernedChatModel[1];
		self[0] = new GovernedChatModel(openAi, properties, Clock.systemUTC(), Sleeper.SYSTEM,
			() -> ThreadLocalRandom.current().nextLong(), new PromptGovernance(AiGovernanceProperties.internalOnly()),
			AiFastModelProperties.none(), () -> ChatClient.builder(self[0]));
		// 도구를 먼저 만든다. thenReturn(...) 안에서 만들면 그 안의 다른 가짜 설정과 겹쳐 Mockito가 멈춘다.
		final List<ToolCallback> tools = recordedTools(calls);
		final AssistantToolSet toolSet = mock(AssistantToolSet.class);
		when(toolSet.callbacks()).thenReturn(tools);
		return new ToolCallingAiAgentService(self[0], new ChatPromptBuilder(CLOCK), toolSet, properties, CLOCK);
	}

	private static AiLlmProperties properties() {
		final String baseUrl = System.getenv("AI_LLM_BASE_URL");
		final String model = System.getenv("AI_LLM_MODEL");
		assumeTrue(baseUrl != null && !baseUrl.isBlank(), "AI_LLM_BASE_URL이 없다");
		assumeTrue(model != null && !model.isBlank(), "AI_LLM_MODEL이 없다");
		return new AiLlmProperties(baseUrl, model, System.getenv("AI_LLM_API_KEY"), Duration.ofSeconds(5),
			Duration.ofSeconds(120), Duration.ofSeconds(180), 2, Duration.ofMillis(500), Duration.ofSeconds(4));
	}

	/** AssistantToolSet과 같은 순서·같은 가드로 도구 7개를 만들고, 맨 바깥에 호출 기록을 씌운다. */
	private static List<ToolCallback> recordedTools(final List<Call> calls) {
		final AuditingToolCallback auditing = new AuditingToolCallback(mock(AuditLogger.class),
			new TransactionTemplate(mock(PlatformTransactionManager.class)));
		final ToolResultLimiter limiter = new ToolResultLimiter(ToolResultLimiter.DEFAULT_MAX_CHARS);
		final ProjectDataGuard guard = mock(ProjectDataGuard.class);
		when(guard.canReadProjects(USER_ID)).thenReturn(true);
		final List<ToolCallback> tools = new ArrayList<>();
		for (final ToolCallback callback : ToolCallbacks.from(
			new SearchKnowledgeTool(mock(KnowledgeEvidenceFinder.class)),
			new SearchNotesTool(mock(NoteRepository.class), mock(NoteAccessPolicy.class)),
			new SearchTasksTool(todoFeedService(), wbsTaskService(), guard, CLOCK),
			new SearchCalendarTool(calendarService(), projectCalendarService(), guard, CLOCK),
			new SearchWorklogsTool(),
			new SearchProjectsTool(),
			new ProposeNoteDraftTool())) {
			tools.add(new Recording(new GuardedToolCallback(callback, limiter, auditing), calls));
		}
		return tools;
	}

	private static AgentRequest request(final IntentCase intentCase) {
		return new AgentRequest(1L, intentCase.question(), null, List.of(),
			new AgentPageContext(null, intentCase.projectId()), NOW.plusSeconds(120));
	}

	// ===== 가짜 업무 데이터 =====

	private static CalendarService calendarService() {
		final CalendarService service = mock(CalendarService.class);
		when(service.find(anyLong(), any(Instant.class), any(Instant.class), anyInt(), anyInt())).thenReturn(
			new CalendarPage(List.of(
				new CalendarItem(31L, "PERSONAL", "설계 리뷰", Instant.parse("2026-12-18T05:00:00Z"),
					Instant.parse("2026-12-18T06:00:00Z"), false, null, null, null, null),
				new CalendarItem(120L, "TASK", "권한 설계", Instant.parse("2026-12-14T15:00:00Z"),
					Instant.parse("2026-12-19T15:00:00Z"), true, PROJECT_ID, "IN_PROGRESS", 60, null)), false));
		return service;
	}

	private static ProjectCalendarService projectCalendarService() {
		final ProjectCalendarService service = mock(ProjectCalendarService.class);
		when(service.find(anyLong(), anyLong(), any(Instant.class), any(Instant.class))).thenReturn(List.of(
			new ProjectCalendarItem("EVENT", 51L, "중간 보고", Instant.parse("2026-12-22T01:00:00Z"),
				Instant.parse("2026-12-22T02:00:00Z"), false)));
		return service;
	}

	private static TodoFeedService todoFeedService() {
		final TodoFeedService service = mock(TodoFeedService.class);
		when(service.findPage(anyLong(), anyBoolean(), anyInt(), anyInt(), any())).thenReturn(new CursorPage<>(List.of(
			new TodoItem(11L, "PERSONAL", "보고서 정리", LocalDate.parse("2026-12-18"), false, null, null, null, null, 1,
				false, null),
			new TodoItem(120L, "TASK", "권한 설계", LocalDate.parse("2026-12-16"), false, null, PROJECT_ID, "IN_PROGRESS",
				"포털 고도화", 2, true, null)), null, false));
		return service;
	}

	private static WbsTaskService wbsTaskService() {
		final WbsTaskService service = mock(WbsTaskService.class);
		when(service.findTree(anyLong(), anyLong())).thenReturn(List.of(
			wbs(201L, "권한 설계", "2026-12-16", WbsTaskStatus.IN_PROGRESS, 60, USER_ID),
			wbs(202L, "API 명세 검토", "2026-12-19", WbsTaskStatus.REVIEW, 90, OTHER_ID),
			wbs(203L, "통합 테스트", "2026-12-24", WbsTaskStatus.TODO, 0, USER_ID)));
		return service;
	}

	private static WbsTreeNode wbs(final Long id, final String name, final String end, final WbsTaskStatus status,
		final int progress, final Long assignee) {
		final WbsTask task = WbsTask.task(PROJECT_ID, 1, new TaskDetails(name, null, Set.of(assignee),
			LocalDate.parse("2026-12-01"), LocalDate.parse(end), null), WbsItemSource.MANUAL, 1L);
		ReflectionTestUtils.setField(task, "id", id);
		ReflectionTestUtils.setField(task, "status", status);
		ReflectionTestUtils.setField(task, "progress", progress);
		return new WbsTreeNode(task, Map.of(), List.of());
	}

	// ===== 출력 도우미 =====

	/** 오류 이름과 메시지, 처음 발생한 위치까지 보여 준다. 업무 오류(CustomException)는 오류 코드만 보여 준다. */
	private static String describe(final RuntimeException exception) {
		Throwable current = exception;
		while (current != null) {
			if (current instanceof CustomException custom) {
				return custom.getErrorCode().name();
			}
			current = current.getCause();
		}
		final StackTraceElement where = exception.getStackTrace().length == 0 ? null : exception.getStackTrace()[0];
		return exception.getClass().getSimpleName() + ": " + exception.getMessage()
			+ (where == null ? "" : " @ " + where.getClassName() + "." + where.getMethodName());
	}

	private static String shorten(final String text) {
		if (text == null) {
			return "";
		}
		final String oneLine = text.replace('\n', ' ').strip();
		return oneLine.length() <= 120 ? oneLine : oneLine.substring(0, 120) + "…";
	}

	/** 모델이 부른 도구 이름과 인자를 그대로 기록하고 실제 도구(가드 포함)에 넘긴다. */
	private static final class Recording implements ToolCallback {

		private final ToolCallback delegate;
		private final List<Call> calls;

		Recording(final ToolCallback delegate, final List<Call> calls) {
			this.delegate = delegate;
			this.calls = calls;
		}

		@Override
		public ToolDefinition getToolDefinition() {
			return delegate.getToolDefinition();
		}

		@Override
		public ToolMetadata getToolMetadata() {
			return delegate.getToolMetadata();
		}

		@Override
		public String call(final String toolInput) {
			calls.add(new Call(getToolDefinition().name(), toolInput));
			return delegate.call(toolInput);
		}

		@Override
		public String call(final String toolInput, final ToolContext toolContext) {
			calls.add(new Call(getToolDefinition().name(), toolInput));
			return delegate.call(toolInput, toolContext);
		}
	}
}
