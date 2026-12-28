package org.wonik.coreviaai_be.domain.ai.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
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
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.domain.chat.service.ChatPromptBuilder;
import org.wonik.aiserver.llm.AiFastModelProperties;
import org.wonik.aiserver.llm.AiGovernanceProperties;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.GovernedChatModel;
import org.wonik.aiserver.llm.PromptGovernance;
import org.wonik.aiserver.llm.StreamChunkIdFiller;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentPageContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentResult;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.AuditingToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.GuardedToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.config.AssistantToolSet;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.navigation.OpenRiskReportTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.calendar.SearchCalendarTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.document.ReadDocumentTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.knowledge.SearchKnowledgeTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.meeting.SearchMeetingsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note.SearchNotesTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note.SearchProjectNotesTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.GetProjectRisksTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.GetProjectStatusTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.GetRiskRecommendationsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.SearchProjectsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.task.SearchTasksTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.worklog.SearchWorklogsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.write.note.ProposeNoteDraftTool;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeEvidenceFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteService;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.MeetingItemSource;
import org.wonik.coreviaai_be.domain.feature.meeting.service.MeetingService;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingActionItemResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingAttendeeResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDecisionResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingSummaryResult;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteView;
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
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskDetailService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.WbsTaskService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.TaskDetail;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTreeNode;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse;
import org.wonik.coreviaai_be.domain.management.report.service.WeeklyReportService;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDashboardSummary;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Candidate;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.EvaluationStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScoreQueryService;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.coreviaai_be.domain.management.worklog.service.WorklogTaskService;
import org.wonik.coreviaai_be.domain.management.worklog.service.result.WorklogTaskPage;
import org.wonik.coreviaai_be.domain.management.worklog.service.result.WorklogTaskResult;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.service.ProjectQueryService;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectSummaryResult;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.time.Sleeper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 챗봇이 자연어 질문을 듣고 일정·업무·프로젝트·회의록 도구와 조건을 제대로 고르는지 실제 LLM으로 재는 수동 평가(SCRUM-204).
 * <p>
 * 운영과 같은 시스템 지시(ChatPromptBuilder), 같은 도구 14개와 가드(GuardedToolCallback), 같은 Agent 서비스를 쓰고,
 * 도구 뒤의 업무 서비스만 가짜 데이터로 바꾼다(DB 없음). 모델이 부른 도구 이름과 인자를 기록해 질문별 정답과 비교한다.
 * 오늘은 2026-12-17(목, 한국 시간)로 고정한다. 날짜를 묻는 질문은 그 날짜가 들어간 기간이면 정답으로 본다.
 * 프로젝트를 이름으로 말하는 질문은 프로젝트 찾기(search_projects)로 ID를 얻은 뒤, 그 ID로 일정·업무·회의 도구를 불러야 정답이다.
 * 가짜 주간 현황 서비스는 어느 프로젝트·기간이든 같은 현황을 돌려준다(기간은 모델이 보낸 인자로 비교한다).
 * 가짜 위험 분석 서비스는 어느 프로젝트든 같은 점수·지연 원인을 돌려준다.
 * 가짜 프로젝트 노트 서비스는 어느 프로젝트든 같은 노트 3개(API 명세 정리·회의 메모·디자인 가이드)를 돌려주고, 찾는 말은 도구가 직접 거른다.
 * 가짜 회의록 서비스는 키워드가 제목·본문·결정·할 일에 들어 있는 회의만 돌려준다(날짜 조건은 도구가 직접 거른다).
 * AI_LLM_API_KEY가 없으면 건너뛴다. 필요한 환경변수: AI_LLM_BASE_URL, AI_LLM_MODEL, AI_LLM_API_KEY.
 * 목표: 45개 중 80% 이상 정답.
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
	private static final String PROJECTS = AgentToolNames.SEARCH_PROJECTS;
	private static final String MEETINGS = AgentToolNames.SEARCH_MEETINGS;
	/** 가짜 프로젝트 목록에서 '사내 업무포털 고도화'의 ID. 화면 프로젝트(PROJECT_ID)와 같게 둔다. */
	private static final Long PORTAL_ID = PROJECT_ID;
	private static final Long ERP_ID = 9L;
	private static final Long NOTE_ID = 55L;
	private static final Long TASK_ID = 201L;
	private static final Long LAST_WEEK_MEETING_ID = 102L;
	private static final String READ = AgentToolNames.READ_DOCUMENT;
	private static final String SAVE = AgentToolNames.PROPOSE_NOTE_DRAFT;
	private static final String STATUS = AgentToolNames.GET_PROJECT_STATUS;
	private static final String WORKLOGS = AgentToolNames.SEARCH_WORKLOGS;
	private static final String RISKS = AgentToolNames.GET_PROJECT_RISKS;
	private static final String RECOMMEND = AgentToolNames.GET_RISK_RECOMMENDATIONS;
	private static final String OPEN_REPORT = AgentToolNames.OPEN_RISK_REPORT;
	private static final String NOTES = AgentToolNames.SEARCH_NOTES;
	private static final String PROJECT_NOTES = AgentToolNames.SEARCH_PROJECT_NOTES;
	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** 질문 하나와 정답. expects가 비면 도구를 부르지 않아야 정답이고, 있으면 모든 기대 호출이 한 번 이상 있어야 정답이다. */
	private record IntentCase(String id, String question, Long noteId, Long projectId, String expected,
		List<Expect> expects) {

		/** 보고 있는 노트가 없는 질문. */
		IntentCase(final String id, final String question, final Long projectId, final String expected,
			final List<Expect> expects) {
			this(id, question, null, projectId, expected, expects);
		}
	}

	/** 기대하는 도구 호출 하나: 도구 이름과 인자 조건. */
	private record Expect(String tool, Predicate<JsonNode> args) {
	}

	/** 모델이 부른 도구 이름과 인자(JSON 원문). */
	private record Call(String name, String input) {
	}

	@Test
	@DisplayName("[수동] 자연어 질문 45개로 일정·업무·프로젝트·회의·문서 읽기·노트 저장·프로젝트 현황·업무일지·위험 분석·위험 대응 방안·프로젝트 노트 도구와 조건 선택 정확도를 잰다")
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
			System.out.println("[EVAL]    정답 | " + intentCase.expected());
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
			one("C01", "이번 주 내 일정 알려줘", null, "search_calendar · MY · 12/14~12/20",
				CALENDAR, my().and(rangeIs("2026-12-14", "2026-12-20"))),
			one("C02", "내일 뭐 있어?", null, "search_calendar · MY · 12/18",
				CALENDAR, my().and(rangeIs("2026-12-18", "2026-12-18"))),
			one("C03", "12월 24일에 회의 있어?", null, "search_calendar · MY · 12/24가 들어간 기간",
				CALENDAR, my().and(rangeHas("2026-12-24"))),
			one("C04", "다음 주 화요일 일정 알려줘", null, "search_calendar · MY · 12/22가 들어간 기간",
				CALENDAR, my().and(rangeHas("2026-12-22"))),
			one("C05", "이 프로젝트 다음 주 일정 알려줘", PROJECT_ID, "search_calendar · PROJECT · 12/21~12/27",
				CALENDAR, project().and(rangeIs("2026-12-21", "2026-12-27"))),
			one("C06", "내가 맡은 지연 업무 뭐야?", null, "search_tasks · MY · OVERDUE",
				TASKS, my().and(dueIs("OVERDUE"))),
			one("C07", "이번 주 마감인 내 할 일 알려줘", null, "search_tasks · MY · THIS_WEEK",
				TASKS, my().and(dueIs("THIS_WEEK"))),
			one("C08", "이 프로젝트에서 지연된 업무 있어?", PROJECT_ID, "search_tasks · PROJECT · OVERDUE",
				TASKS, project().and(dueIs("OVERDUE"))),
			one("C09", "이 프로젝트 검토 중인 업무 알려줘", PROJECT_ID, "search_tasks · PROJECT · REVIEW",
				TASKS, project().and(statusIs("REVIEW"))),
			one("C10", "이 프로젝트에서 내 업무 진척률 어때?", PROJECT_ID, "search_tasks · PROJECT · mineOnly",
				TASKS, project().and(mineOnly())),
			new IntentCase("C11", "안녕?", null, "도구 안 부름", List.of()),
			new IntentCase("C12", "휴가 규정 알려줘", null, "일정·업무·프로젝트·회의 도구 안 부름", List.of()),
			new IntentCase("C13", "사내 업무포털 고도화 프로젝트에서 지연된 업무 알려줘", null,
				"search_projects(포털) → search_tasks · PROJECT " + PORTAL_ID + " · OVERDUE", List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(TASKS, projectIs(PORTAL_ID).and(dueIs("OVERDUE"))))),
			new IntentCase("C14", "포털 고도화 프로젝트 이번 주 일정 알려줘", null,
				"search_projects(포털) → search_calendar · PROJECT " + PORTAL_ID + " · 12/14~12/20", List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(CALENDAR, projectIs(PORTAL_ID).and(rangeIs("2026-12-14", "2026-12-20"))))),
			one("C15", "ERP 프로젝트 찾아줘", null, "search_projects · ERP", PROJECTS, queryHas("ERP")),
			one("C16", "내가 볼 수 있는 프로젝트 뭐 있어?", null, "search_projects", PROJECTS, args -> true),
			one("C17", "이 프로젝트 지난 주 회의록 알려줘", PROJECT_ID, "search_meetings · 이 프로젝트 · 12/7~12/13",
				MEETINGS, meetingsHere().and(rangeIs("2026-12-07", "2026-12-13"))),
			one("C18", "이 프로젝트 회의에서 결정된 내용 알려줘", PROJECT_ID, "search_meetings · 이 프로젝트",
				MEETINGS, meetingsHere()),
			one("C19", "12월 16일 회의록 보여줘", PROJECT_ID, "search_meetings · 이 프로젝트 · 12/16이 들어간 기간",
				MEETINGS, meetingsHere().and(rangeHas("2026-12-16"))),
			new IntentCase("C20", "포털 고도화 회의에서 로그인 화면 얘기 뭐였어?", null,
				"search_projects(포털) → search_meetings · 프로젝트 " + PORTAL_ID + " · 로그인", List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(MEETINGS, meetingsIn(PORTAL_ID).and(queryHas("로그인"))))),
			new IntentCase("C21", "지금 보고 있는 노트 요약해줘", NOTE_ID, null,
				"read_document · NOTE · 화면 노트(" + NOTE_ID + ")",
				List.of(new Expect(READ, readsScreenNote()))),
			new IntentCase("C22", "이 프로젝트 지난 주 회의록 요약해줘", null, PROJECT_ID,
				"search_meetings · 12/7~12/13 → read_document · MEETING " + LAST_WEEK_MEETING_ID, List.of(
					new Expect(MEETINGS, meetingsHere().and(rangeIs("2026-12-07", "2026-12-13"))),
					new Expect(READ, readsIn("MEETING", LAST_WEEK_MEETING_ID)))),
			new IntentCase("C23", "이 프로젝트의 권한 설계 업무 내용을 자세히 알려줘", null, PROJECT_ID,
				"search_tasks · PROJECT → read_document · TASK " + TASK_ID, List.of(
					new Expect(TASKS, project()),
					new Expect(READ, readsIn("TASK", TASK_ID)))),
			new IntentCase("C24", "지금 보고 있는 노트 요약해서 내 노트로 저장해줘", NOTE_ID, null,
				"read_document · NOTE · 화면 노트(" + NOTE_ID + ") → propose_note_draft · 개인 노트", List.of(
					new Expect(READ, readsScreenNote()),
					new Expect(SAVE, savesPersonal()))),
			new IntentCase("C25", "이 프로젝트 지난 주 회의록 요약해서 노트로 저장해줘", null, PROJECT_ID,
				"search_meetings · 12/7~12/13 → read_document · MEETING " + LAST_WEEK_MEETING_ID
					+ " → propose_note_draft · 개인 노트", List.of(
					new Expect(MEETINGS, meetingsHere().and(rangeIs("2026-12-07", "2026-12-13"))),
					new Expect(READ, readsIn("MEETING", LAST_WEEK_MEETING_ID)),
					new Expect(SAVE, savesPersonal()))),
			one("C26", "이번 주 주간보고서 써줘", PROJECT_ID, "get_project_status · 이 프로젝트 · 12/14~12/20",
				STATUS, statusHere().and(statusRangeIs("2026-12-14", "2026-12-20"))),
			new IntentCase("C27", "사내 업무포털 고도화 프로젝트 이번 주 진행 상황 알려줘", null,
				"search_projects(포털) → get_project_status · 프로젝트 " + PORTAL_ID + " · 12/14~12/20", List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(STATUS, statusIn(PORTAL_ID).and(statusRangeIs("2026-12-14", "2026-12-20"))))),
			one("C28", "이번 달 프로젝트 현황 정리해줘", PROJECT_ID, "get_project_status · 이 프로젝트 · 12/1~12/31",
				STATUS, statusHere().and(statusRangeIs("2026-12-01", "2026-12-31"))),
			new IntentCase("C29", "지난 주 보고서 써줘. 회의 결정 사항도 넣어서", null, PROJECT_ID,
				"get_project_status · 12/7~12/13 + search_meetings · 12/7~12/13", List.of(
					new Expect(STATUS, statusHere().and(statusRangeIs("2026-12-07", "2026-12-13"))),
					new Expect(MEETINGS, meetingsHere().and(rangeIs("2026-12-07", "2026-12-13"))))),
			one("C30", "어제 내가 뭐 했는지 알려줘", null, "search_worklogs · 어제 · 12/16",
				WORKLOGS, worklogRangeIs("2026-12-16", "2026-12-16")),
			one("C31", "지난 주 내 업무일지 정리해줘", null, "search_worklogs · 12/7~12/13",
				WORKLOGS, worklogRangeIs("2026-12-07", "2026-12-13")),
			one("C32", "이번 주 업무일지에서 API 관련 내용만 찾아줘", null, "search_worklogs · 12/14~12/20 · 찾을 말 API",
				WORKLOGS, worklogRangeIs("2026-12-14", "2026-12-20").and(queryHas("API"))),
			one("C33", "이 프로젝트 지금 위험한 거 있어?", PROJECT_ID, "get_project_risks · 이 프로젝트",
				RISKS, meetingsHere()),
			new IntentCase("C34", "사내 업무포털 고도화 프로젝트 왜 위험해? 어떤 업무가 늦어지고 있어?", null,
				"search_projects(포털) → get_project_risks · 프로젝트 " + PORTAL_ID, List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(RISKS, meetingsIn(PORTAL_ID)))),
			one("C35", "이대로 가면 종료일에 영향이 있을까?", PROJECT_ID, "get_project_risks · 이 프로젝트",
				RISKS, meetingsHere()),
			one("C36", "이 프로젝트 노트에서 로그인 관련 내용 찾아줘", PROJECT_ID,
				"search_project_notes · 이 프로젝트 · 찾을 말 로그인",
				PROJECT_NOTES, meetingsHere().and(queryHas("로그인"))),
			new IntentCase("C37", "사내 업무포털 고도화 프로젝트 노트에 디자인 가이드 있어?", null,
				"search_projects(포털) → search_project_notes · 프로젝트 " + PORTAL_ID + " · 찾을 말 디자인", List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(PROJECT_NOTES, meetingsIn(PORTAL_ID).and(queryHas("디자인"))))),
			one("C38", "내 개인 노트에서 로그인 내용 찾아줘", null, "search_notes · 찾을 말 로그인",
				NOTES, queryHas("로그인")),
			one("C39", "이 프로젝트 위험을 줄이려면 어떻게 해야 해?", PROJECT_ID, "get_risk_recommendations · 이 프로젝트",
				RECOMMEND, meetingsHere()),
			new IntentCase("C40", "사내 업무포털 고도화 프로젝트 지연을 줄일 대응 방안 알려줘", null,
				"search_projects(포털) → get_risk_recommendations · 프로젝트 " + PORTAL_ID, List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(RECOMMEND, meetingsIn(PORTAL_ID)))),
			one("C41", "위험 점수 낮추는 방법 추천해줘", PROJECT_ID, "get_risk_recommendations · 이 프로젝트",
				RECOMMEND, meetingsHere()),
			one("C42", "오늘 한 일로 업무일지 써줘", null, "search_worklogs · 오늘 · 12/17",
				WORKLOGS, worklogRangeIs("2026-12-17", "2026-12-17")),
			new IntentCase("C43", "오늘 한 일로 업무일지 써서 내 노트에 저장해줘", null, null,
				"search_worklogs · 오늘 · 12/17 → propose_note_draft · 개인 노트", List.of(
					new Expect(WORKLOGS, worklogRangeIs("2026-12-17", "2026-12-17")),
					new Expect(SAVE, savesPersonal()))),
			one("C44", "이 프로젝트 리스크 보고서 만들어줘", PROJECT_ID, "open_risk_report · 이 프로젝트",
				OPEN_REPORT, meetingsHere()),
			new IntentCase("C45", "사내 업무포털 고도화 프로젝트 리스크 보고서 보여줘", null,
				"search_projects(포털) → open_risk_report · 프로젝트 " + PORTAL_ID, List.of(
					new Expect(PROJECTS, queryHas("포털")),
					new Expect(OPEN_REPORT, meetingsIn(PORTAL_ID)))));
	}

	/** 도구 하나만 기대하는 질문. */
	private static IntentCase one(final String id, final String question, final Long projectId, final String expected,
		final String tool, final Predicate<JsonNode> args) {
		return new IntentCase(id, question, projectId, expected, List.of(new Expect(tool, args)));
	}

	/** 기대 호출이 없으면 일정·업무·프로젝트·회의 도구를 하나도 부르지 않아야 하고, 있으면 기대 호출마다 맞는 호출이 하나 이상 있어야 한다. */
	private static boolean judge(final IntentCase intentCase, final List<Call> made) {
		if (intentCase.expects().isEmpty()) {
			return made.stream()
				.noneMatch(call -> Set.of(CALENDAR, TASKS, PROJECTS, MEETINGS, READ, SAVE, STATUS, WORKLOGS, RISKS, RECOMMEND, OPEN_REPORT, PROJECT_NOTES).contains(call.name()));
		}
		return intentCase.expects().stream().allMatch(expect -> made.stream()
			.anyMatch(call -> expect.tool().equals(call.name()) && expect.args().test(parse(call.input()))));
	}

	// ===== 정답 조건 =====

	private static Predicate<JsonNode> my() {
		return args -> Set.of("", "MY").contains(text(args, "scope"));
	}

	/** 화면 프로젝트를 그대로 쓰거나(projectId 비움) 같은 프로젝트를 직접 지정하면 정답이다. */
	private static Predicate<JsonNode> project() {
		return args -> "PROJECT".equals(text(args, "scope"))
				&& Set.of("", "0", String.valueOf(PROJECT_ID)).contains(raw(args, "projectId"));
	}

	/** 사용자가 이름으로 말한 프로젝트: 프로젝트 찾기로 얻은 ID를 그대로 넣어야 정답이다. */
	private static Predicate<JsonNode> projectIs(final Long projectId) {
		return args -> "PROJECT".equals(text(args, "scope")) && String.valueOf(projectId).equals(raw(args, "projectId"));
	}

	/** 회의 도구는 scope가 없다. 화면 프로젝트를 그대로 쓰거나(projectId 비움) 같은 프로젝트를 직접 지정하면 정답이다. */
	private static Predicate<JsonNode> meetingsHere() {
		return args -> Set.of("", "0", String.valueOf(PROJECT_ID)).contains(raw(args, "projectId"));
	}

	/** 회의 도구에 프로젝트 찾기로 얻은 ID를 그대로 넣어야 정답이다. */
	private static Predicate<JsonNode> meetingsIn(final Long projectId) {
		return args -> String.valueOf(projectId).equals(raw(args, "projectId"));
	}

	/** 문서 읽기 도구에 검색 결과의 종류와 ID를 그대로 넣어야 정답이다. */
	private static Predicate<JsonNode> reads(final String type, final Long id) {
		return args -> type.equals(text(args, "sourceType")) && String.valueOf(id).equals(raw(args, "sourceId"));
	}

	/** 위에 더해, 프로젝트 ID는 비우거나 화면 프로젝트와 같아야 한다. */
	private static Predicate<JsonNode> readsIn(final String type, final Long id) {
		return reads(type, id).and(meetingsHere());
	}

	/** 보고 있는 노트: ID를 비우거나 0이거나 그 노트 ID여야 정답이다. */
	private static Predicate<JsonNode> readsScreenNote() {
		return args -> "NOTE".equals(text(args, "sourceType"))
			&& Set.of("", "0", String.valueOf(NOTE_ID)).contains(raw(args, "sourceId"));
	}

	/** 저장 제안: 폴더를 정하지 않아야(비우거나 0) 개인 노트 수신함이다. 제목과 본문이 있어야 한다. 프로젝트 노트 입력은 없다. */
	private static Predicate<JsonNode> savesPersonal() {
		return args -> Set.of("", "0").contains(raw(args, "folderId"))
			&& !raw(args, "title").isBlank() && !raw(args, "content").isBlank();
	}

	/** 현황 도구: 화면 프로젝트를 그대로 쓰거나(projectId 비움) 같은 프로젝트를 직접 지정하면 정답이다. */
	private static Predicate<JsonNode> statusHere() {
		return meetingsHere();
	}

	/** 현황 도구에 프로젝트 찾기로 얻은 ID를 그대로 넣어야 정답이다. */
	private static Predicate<JsonNode> statusIn(final Long projectId) {
		return meetingsIn(projectId);
	}

	/** 현황 도구는 기간을 비우면 이번 주로 본다. */
	private static Predicate<JsonNode> statusRangeIs(final String from, final String to) {
		return args -> {
			final LocalDate[] range = text(args, "period").isEmpty() ? week(TODAY) : range(args);
			return range != null && range[0].equals(LocalDate.parse(from)) && range[1].equals(LocalDate.parse(to));
		};
	}

	private static Predicate<JsonNode> queryHas(final String keyword) {
		return args -> text(args, "query").contains(keyword.toUpperCase(Locale.ROOT));
	}

	private static Predicate<JsonNode> rangeIs(final String from, final String to) {
		return args -> {
			final LocalDate[] range = range(args);
			return range != null && range[0].equals(LocalDate.parse(from)) && range[1].equals(LocalDate.parse(to));
		};
	}

	/** 업무일지 도구는 YESTERDAY도 받는다. 나머지 기간은 다른 도구와 같이 계산한다. */
	private static Predicate<JsonNode> worklogRangeIs(final String from, final String to) {
		return args -> {
			final LocalDate[] range = "YESTERDAY".equals(text(args, "period"))
				? new LocalDate[] {TODAY.minusDays(1), TODAY.minusDays(1)} : range(args);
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

	/** 일정·회의 도구 인자로 서버가 계산할 기간(한국 날짜, 양끝 포함). 계산할 수 없으면 null. */
	private static LocalDate[] range(final JsonNode args) {
		return switch (text(args, "period")) {
			case "TODAY" -> new LocalDate[] {TODAY, TODAY};
			case "TOMORROW" -> new LocalDate[] {TODAY.plusDays(1), TODAY.plusDays(1)};
			case "THIS_WEEK" -> week(TODAY);
			case "NEXT_WEEK" -> week(TODAY.plusWeeks(1));
			case "LAST_WEEK" -> week(TODAY.minusWeeks(1));
			case "THIS_MONTH" -> month(TODAY);
			case "LAST_MONTH" -> month(TODAY.minusMonths(1));
			case "CUSTOM" -> custom(args);
			default -> null;
		};
	}

	private static LocalDate[] week(final LocalDate day) {
		final LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		return new LocalDate[] {monday, monday.plusDays(6)};
	}

	private static LocalDate[] month(final LocalDate day) {
		return new LocalDate[] {day.withDayOfMonth(1), day.with(TemporalAdjusters.lastDayOfMonth())};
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
			.httpClientBuilderCustomizer(new StreamChunkIdFiller())
			.build();
		final GovernedChatModel[] self = new GovernedChatModel[1];
		self[0] = new GovernedChatModel(openAi, properties, Clock.systemUTC(), Sleeper.SYSTEM,
			() -> ThreadLocalRandom.current().nextLong(), new PromptGovernance(AiGovernanceProperties.internalOnly()),
			AiFastModelProperties.none(), () -> ChatClient.builder(self[0]));
		// 도구를 먼저 만든다. thenReturn(...) 안에서 만들면 그 안의 다른 가짜 설정과 겹쳐 Mockito가 멈춘다.
		final List<ToolCallback> tools = recordedTools(calls);
		final AssistantToolSet toolSet = mock(AssistantToolSet.class);
		when(toolSet.callbacks()).thenReturn(tools);
		return new ToolCallingAiAgentService(self[0], new ChatPromptBuilder(CLOCK), toolSet, properties, CLOCK,
			new AssistantTextMasker(""));
	}

	private static AiLlmProperties properties() {
		final String baseUrl = System.getenv("AI_LLM_BASE_URL");
		final String model = System.getenv("AI_LLM_MODEL");
		assumeTrue(baseUrl != null && !baseUrl.isBlank(), "AI_LLM_BASE_URL이 없다");
		assumeTrue(model != null && !model.isBlank(), "AI_LLM_MODEL이 없다");
		return new AiLlmProperties(baseUrl, model, System.getenv("AI_LLM_API_KEY"), Duration.ofSeconds(5),
			Duration.ofSeconds(120), Duration.ofSeconds(180), 2, Duration.ofMillis(500), Duration.ofSeconds(4));
	}

	/** AssistantToolSet과 같은 순서·같은 가드로 도구 14개를 만들고, 맨 바깥에 호출 기록을 씌운다. */
	private static List<ToolCallback> recordedTools(final List<Call> calls) {
		final AuditingToolCallback auditing = new AuditingToolCallback(mock(AuditLogger.class),
			new TransactionTemplate(mock(PlatformTransactionManager.class)));
		final ToolResultLimiter limiter = new ToolResultLimiter(ToolResultLimiter.DEFAULT_MAX_CHARS);
		final ProjectDataGuard guard = mock(ProjectDataGuard.class);
		when(guard.canReadProjects(USER_ID)).thenReturn(true);
		final List<ToolCallback> tools = new ArrayList<>();
		final AssistantTextMasker masker = new AssistantTextMasker("");
		for (final ToolCallback callback : ToolCallbacks.from(
			new SearchKnowledgeTool(mock(KnowledgeEvidenceFinder.class), mock(KnowledgeHubCompanyNoteFinder.class), masker),
			new SearchNotesTool(mock(NoteRepository.class), mock(NoteAccessPolicy.class),
				mock(DocumentChunkIndex.class), masker),
			new SearchProjectNotesTool(projectNoteService(), readableNotePolicy(), mock(ProjectAccessPolicy.class),
				noteFeatureRepository(), guard, masker),
			new SearchTasksTool(todoFeedService(), wbsTaskService(), guard, CLOCK, masker),
			new SearchCalendarTool(calendarService(), projectCalendarService(), guard, CLOCK, masker),
			new SearchWorklogsTool(worklogRepository(), worklogTaskService(), CLOCK, masker),
			new SearchProjectsTool(projectQueryService(), guard, masker),
			new SearchMeetingsTool(meetingService(), guard, CLOCK, masker),
			new ReadDocumentTool(noteService(), mock(KnowledgeHubBrowseService.class),
				mock(KnowledgeHubCompanyNoteService.class), meetingService(), taskDetailService(), guard, masker),
			new GetProjectStatusTool(weeklyReportService(), guard, CLOCK, masker),
			new GetProjectRisksTool(riskScoreQueryService(), riskDetectionQueryService(), guard, CLOCK, masker),
			new GetRiskRecommendationsTool(riskRecommendationService(), riskDetectionQueryService(), manualSnapshotRepository(),
				guard, CLOCK, masker),
			new OpenRiskReportTool(riskDetectionQueryService(), guard),
			new ProposeNoteDraftTool())) {
			tools.add(new Recording(new GuardedToolCallback(callback, limiter, auditing), calls));
		}
		return tools;
	}

	private static AgentRequest request(final IntentCase intentCase) {
		return new AgentRequest(1L, intentCase.question(), null, List.of(),
			new AgentPageContext(intentCase.noteId(), intentCase.projectId()), NOW.plusSeconds(120));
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

	/**
	 * 가짜 회의록 서비스. 회의 3개(12/16 주간 회의, 12/10 UI 디자인 리뷰, 12/3 킥오프)를 최신순으로 돌려준다.
	 * 키워드가 제목·본문·결정·할 일 중 하나에 들어 있는 회의만 남긴다. 날짜 조건은 도구가 직접 거른다.
	 * '로그인'은 12/10 회의의 본문에만 있어서, 모델이 본문 발췌를 받는지도 함께 볼 수 있다.
	 */
	private static MeetingService meetingService() {
		final List<MeetingDetailResult> meetings = fakeMeetings();
		final MeetingService service = mock(MeetingService.class);
		when(service.findPage(anyLong(), anyLong(), any(), any(), anyInt())).thenAnswer(invocation -> {
			final String keyword = invocation.getArgument(2) == null
				? "" : invocation.getArgument(2, String.class).strip().toLowerCase(Locale.ROOT);
			final List<MeetingSummaryResult> found = meetings.stream()
				.filter(meeting -> keyword.isEmpty() || contains(meeting, keyword))
				.sorted(Comparator.comparing(MeetingDetailResult::heldAt).reversed())
				.map(meeting -> new MeetingSummaryResult(meeting.id(), meeting.title(), meeting.heldAt(),
					meeting.authorUserId(), meeting.authorName(), meeting.version(), meeting.createdAt(),
					meeting.updatedAt()))
				.toList();
			return new CursorPage<>(found, null, false);
		});
		when(service.get(anyLong(), anyLong(), anyLong())).thenAnswer(invocation -> {
			final Long meetingId = invocation.getArgument(2, Long.class);
			return meetings.stream().filter(meeting -> meeting.id().equals(meetingId)).findFirst().orElseThrow();
		});
		return service;
	}

	private static boolean contains(final MeetingDetailResult meeting, final String keyword) {
		final StringBuilder all = new StringBuilder(meeting.title()).append(' ').append(meeting.content());
		meeting.decisions().forEach(decision -> all.append(' ').append(decision.content()));
		meeting.actionItems().forEach(item -> all.append(' ').append(item.content()));
		return all.toString().toLowerCase(Locale.ROOT).contains(keyword);
	}

	private static List<MeetingDetailResult> fakeMeetings() {
		final Instant created = Instant.parse("2026-12-01T00:00:00Z");
		final List<MeetingAttendeeResult> attendees = List.of(new MeetingAttendeeResult(1L, USER_ID, "참석자", false));
		return List.of(
			new MeetingDetailResult(103L, PROJECT_ID, "주간 정기 회의", Instant.parse("2026-12-16T01:00:00Z"),
				"이번 주 진행 상황을 공유했다. 권한 설계가 늦어진 이유를 논의했다.", OTHER_ID, "작성자", 1L, attendees,
				List.of(new MeetingDecisionResult(1L, "API 명세 검토는 12월 19일까지 마친다.", 1, MeetingItemSource.MANUAL)),
				List.of(new MeetingActionItemResult(1L, "권한 설계 문서 보완", USER_ID, "담당자",
					LocalDate.parse("2026-12-19"), ActionItemStatus.CONVERTED, MeetingItemSource.MANUAL, 120L)),
				created, created),
			new MeetingDetailResult(102L, PROJECT_ID, "UI 디자인 리뷰", Instant.parse("2026-12-10T05:00:00Z"),
				"로그인 화면의 버튼 위치와 오류 문구를 검토했다. 모바일 화면은 다음 회의에서 다룬다.", OTHER_ID, "작성자", 1L,
				attendees,
				List.of(new MeetingDecisionResult(2L, "오류 문구를 쉬운 말로 바꾼다.", 1, MeetingItemSource.MANUAL)),
				List.of(), created, created),
			new MeetingDetailResult(101L, PROJECT_ID, "프로젝트 킥오프", Instant.parse("2026-12-03T05:00:00Z"),
				"범위와 일정, 역할을 정했다.", OTHER_ID, "작성자", 1L, attendees,
				List.of(new MeetingDecisionResult(3L, "배포는 12월 말을 목표로 한다.", 1, MeetingItemSource.MANUAL)),
				List.of(new MeetingActionItemResult(2L, "WBS 초안 작성", USER_ID, "담당자",
					LocalDate.parse("2026-12-08"), ActionItemStatus.OPEN, MeetingItemSource.MANUAL, null)),
				created, created));
	}

	/** 볼 수 있는 프로젝트 두 개. 프로젝트 가짜 객체를 먼저 만든다(thenReturn 안에서 만들면 Mockito가 멈춘다). */
	private static ProjectQueryService projectQueryService() {
		final List<ProjectSummaryResult> projects = List.of(
			project(PORTAL_ID, "OPS-01", "사내 업무포털 고도화", List.of(ProjectActor.PM)),
			project(ERP_ID, "ERP-02", "ERP 재구축", List.of(ProjectActor.DEVELOPER)));
		final ProjectQueryService service = mock(ProjectQueryService.class);
		when(service.findPage(anyLong(), any(), any(), any(), any(), anyBoolean()))
			.thenReturn(new CursorPage<>(projects, null, false));
		return service;
	}

	private static ProjectSummaryResult project(final Long id, final String code, final String name,
		final List<ProjectActor> myActors) {
		final Project project = mock(Project.class);
		when(project.getId()).thenReturn(id);
		when(project.getCode()).thenReturn(code);
		when(project.getName()).thenReturn(name);
		when(project.getStatus()).thenReturn(ProjectStatus.IN_PROGRESS);
		when(project.getStartDate()).thenReturn(LocalDate.parse("2026-09-01"));
		when(project.getEndDate()).thenReturn(LocalDate.parse("2026-12-18"));
		return new ProjectSummaryResult(project, List.of(), List.of(), myActors);
	}

	/** 가짜 업무일지 저장소. 질문한 기간에 든 일지만 돌려준다. 목록을 먼저 만든다. */
	private static WorklogRepository worklogRepository() {
		final List<Worklog> logs = List.of(
			worklog(501L, "2026-12-08", "로그인 API 설계 회의에 참석했다."),
			worklog(502L, "2026-12-10", "DB 스키마를 검토했다."),
			worklog(503L, "2026-12-15", "권한 설계 문서를 쓰고 API 연동을 점검했다."),
			worklog(504L, "2026-12-16", "통합 테스트 시나리오를 정리했다."),
			// 업무 기록만 남기고 일지 글은 쓰지 않은 날(서버는 이때 글 없는 일지 행을 만든다)
			worklog(505L, "2026-12-17", null));
		final WorklogRepository repository = mock(WorklogRepository.class);
		when(repository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(anyLong(), any(LocalDate.class), any(LocalDate.class)))
			.thenAnswer(invocation -> logs.stream()
				.filter(log -> !log.getLogDate().isBefore(invocation.getArgument(1, LocalDate.class))
					&& !log.getLogDate().isAfter(invocation.getArgument(2, LocalDate.class)))
				.toList());
		return repository;
	}

	private static Worklog worklog(final Long id, final String date, final String content) {
		final Worklog log = Worklog.create(USER_ID, LocalDate.parse(date), content);
		ReflectionTestUtils.setField(log, "id", id);
		return log;
	}

	/** 가짜 업무 기록 서비스. 12/16과 12/17 일지에만 업무 기록 한 건씩 있다. */
	private static WorklogTaskService worklogTaskService() {
		final WorklogTaskService service = mock(WorklogTaskService.class);
		final WorklogTaskResult before = new WorklogTaskResult(601L, 120L, USER_ID, LocalDate.parse("2026-12-16"),
			"권한 설계 문서 작성", 60, 120, false, 0L);
		final WorklogTaskResult today = new WorklogTaskResult(602L, 121L, USER_ID, LocalDate.parse("2026-12-17"),
			"챗봇 업무일지 조회 도구 구현", 80, 180, false, 0L);
		when(service.findOwned(anyLong(), any(LocalDate.class), anyInt(), anyInt())).thenAnswer(invocation -> {
			final LocalDate date = invocation.getArgument(1, LocalDate.class);
			if (LocalDate.parse("2026-12-16").equals(date)) {
				return new WorklogTaskPage(List.of(before), false);
			}
			if (LocalDate.parse("2026-12-17").equals(date)) {
				return new WorklogTaskPage(List.of(today), false);
			}
			return new WorklogTaskPage(List.of(), false);
		});
		return service;
	}

	/** 가짜 주간 현황 서비스. 어느 프로젝트·기간이든 같은 현황을 돌려준다. 응답을 먼저 만든다(thenReturn 안에서 만들면 Mockito가 멈춘다). */
	private static WeeklyReportService weeklyReportService() {
		final WeeklyReportResponse response = new WeeklyReportResponse(
			LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-20"), 46, "개발",
			List.of(new WeeklyReportResponse.TaskLine(11L, "로그인 화면 개발", 100, "DONE", LocalDate.parse("2026-12-15"))),
			List.of(new WeeklyReportResponse.TaskLine(120L, "권한 설계", 60, "IN_PROGRESS", LocalDate.parse("2026-12-18"))),
			List.of(new WeeklyReportResponse.TaskLine(13L, "통합 테스트", 0, "TODO", LocalDate.parse("2026-12-23"))),
			List.of(new WeeklyReportResponse.MilestoneLine(21L, "1차 오픈", LocalDate.parse("2026-12-24"))),
			List.of(new WeeklyReportResponse.IssueLine(31L, "검색 지연", "MAJOR", "OPEN")),
			2, 1, 0, 3, "이번 기간 로그인 화면을 마쳤고 권한 설계를 진행 중입니다.", List.of("지연 2건의 일정을 조정해 주세요."));
		final WeeklyReportService service = mock(WeeklyReportService.class);
		when(service.draft(anyLong(), anyLong(), any(LocalDate.class), any(LocalDate.class), any(AuditActor.class)))
			.thenReturn(response);
		return service;
	}

	/** 가짜 프로젝트 노트 서비스. 어느 프로젝트든 노트 3개를 돌려준다. 노트를 먼저 만든다(thenReturn 안에서 만들면 Mockito가 멈춘다). */
	private static NoteService projectNoteService() {
		final List<Note> notes = List.of(
			projectNote(901L, "API 명세 정리", "로그인 API의 요청과 응답 형식을 정리했다. 오류 코드는 표로 관리한다."),
			projectNote(902L, "회의 메모", "주간 회의에서 일정 변경을 논의했다."),
			projectNote(903L, "디자인 가이드", "버튼과 색상 규칙을 정리한 문서이다."));
		final NoteService service = mock(NoteService.class);
		when(service.listProjectNotes(anyLong())).thenReturn(notes);
		return service;
	}

	private static Note projectNote(final Long id, final String title, final String content) {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(id);
		when(note.getTitle()).thenReturn(title);
		when(note.getContent()).thenReturn(content);
		return note;
	}

	/** 모든 노트를 읽을 수 있다고 답하는 가짜 노트 접근 정책. */
	private static NoteAccessPolicy readableNotePolicy() {
		final NoteAccessPolicy policy = mock(NoteAccessPolicy.class);
		when(policy.canRead(any(Note.class), anyLong())).thenReturn(true);
		return policy;
	}

	/** 노트 기능이 켜진 프로젝트로 답하는 가짜 저장소. */
	private static ProjectFeatureAssignmentRepository noteFeatureRepository() {
		final ProjectFeatureAssignmentRepository repository = mock(ProjectFeatureAssignmentRepository.class);
		when(repository.existsByProjectIdAndFeature(anyLong(), any(ProjectFeature.class))).thenReturn(true);
		return repository;
	}

	/** 가짜 위험 점수 서비스. 어느 프로젝트든 같은 분석 결과를 돌려준다. 응답을 먼저 만든다. */
	private static RiskScoreQueryService riskScoreQueryService() {
		final RiskDashboardSummary summary = new RiskDashboardSummary(100L, LocalDate.parse("2026-12-16"),
			Instant.parse("2026-12-16T06:00:00Z"), "v1", 72, 30, 4L, 3L, 2L, 15L, 6L, 2L, 1L, 2L, 5L,
			LocalDate.parse("2026-12-31"), LocalDate.parse("2027-01-06"), 6);
		final RiskScoreResponse response = new RiskScoreResponse(PROJECT_ID, 100L, summary.baseDate(),
			summary.calculatedAt(), "v1", 72, null, summary, null);
		final RiskScoreQueryService service = mock(RiskScoreQueryService.class);
		when(service.find(anyLong(), anyLong(), any(), anyBoolean())).thenReturn(response);
		return service;
	}

	/** 가짜 위험 감지 서비스. 어느 프로젝트든 지연 원인 두 건을 돌려준다. */
	private static RiskDetectionQueryService riskDetectionQueryService() {
		final RiskDetectionListResponse response = new RiskDetectionListResponse(LocalDate.parse("2026-12-16"), List.of(
			new RiskDetectionListResponse.Item(1L, "OVERDUE", "TASK", 120L, "권한 설계", BigDecimal.ONE, 6),
			new RiskDetectionListResponse.Item(2L, "MILESTONE_AT_RISK", "MILESTONE", 21L, "1차 오픈", BigDecimal.ONE, 3)));
		final RiskDetectionQueryService service = mock(RiskDetectionQueryService.class);
		when(service.findDelays(anyLong(), anyLong())).thenReturn(response);
		return service;
	}

	/** 가짜 위험 대응 방안 서비스. 어느 프로젝트든 지원 인력 투입 방안 한 건을 돌려준다. 응답을 먼저 만든다. */
	private static RiskMitigationRecommendationService riskRecommendationService() {
		final Change change = new Change(ChangeType.SUPPORT, 120L, Set.of(OTHER_ID), BigDecimal.valueOf(2),
			LocalDate.parse("2026-12-18"), null, null, null, null);
		final Candidate candidate = new Candidate("SUPPORT-120-8", "지원 인력 투입 2 MD", List.of(change));
		final Assessment assessment = new Assessment(candidate, EvaluationStatus.IMPROVED, ImpactStatus.PROJECT_END,
			new BigDecimal("72.4"), new BigDecimal("60.1"), new BigDecimal("12.3"), 72, 60, 12,
			LocalDate.parse("2027-01-06"), LocalDate.parse("2026-12-31"), 6, 0);
		final RecommendationView view = new RecommendationView(100L, PROJECT_ID, LocalDate.parse("2026-12-16"),
			LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), "V1", "v1", 72, new BigDecimal("72.4"),
			LocalDate.parse("2027-01-06"), 6, true, 12, false, List.of(new RankedResponse(1, assessment)));
		final RiskMitigationRecommendationService service = mock(RiskMitigationRecommendationService.class);
		when(service.recommend(anyLong(), anyLong(), anyLong())).thenReturn(view);
		return service;
	}

	/** 가짜 위험 분석 저장소. 어느 프로젝트든 수동 분석 한 건이 있다. 분석 기록을 먼저 만든다. */
	private static RiskSnapshotRepository manualSnapshotRepository() {
		final RiskSnapshot snapshot = mock(RiskSnapshot.class);
		when(snapshot.getId()).thenReturn(100L);
		when(snapshot.getCalculatedAt()).thenReturn(Instant.parse("2026-12-16T06:00:00Z"));
		final RiskSnapshotRepository repository = mock(RiskSnapshotRepository.class);
		when(repository.findManualAnalysisHistory(anyLong(), any(Pageable.class))).thenReturn(List.of(snapshot));
		return repository;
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

	/** 가짜 노트 서비스. 화면에서 보고 있는 노트(NOTE_ID) 하나만 읽히고, 다른 ID는 없는 노트로 답한다. */
	private static NoteService noteService() {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(NOTE_ID);
		when(note.getTitle()).thenReturn("주간 정리");
		when(note.getContent()).thenReturn(
			"이번 주에는 로그인 화면 시안을 만들었다. 다음 주에는 권한 설계를 시작하고, 모바일 화면은 그 뒤에 다룬다.");
		final NoteView view = new NoteView(note, false);
		final NoteService service = mock(NoteService.class);
		when(service.getNote(anyLong(), anyLong())).thenAnswer(invocation -> {
			if (NOTE_ID.equals(invocation.getArgument(1, Long.class))) {
				return view;
			}
			throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
		});
		return service;
	}

	/** 가짜 업무 상세 서비스. '권한 설계'(TASK_ID) 업무 하나만 읽히고, 다른 ID는 없는 업무로 답한다. */
	private static TaskDetailService taskDetailService() {
		final WbsTask task = WbsTask.task(PROJECT_ID, 1, new TaskDetails("권한 설계",
			"로그인한 사용자의 권한을 3단계로 나누고, 단계별로 열 수 있는 화면을 정리한다. 설계서는 12월 19일까지 갱신한다.",
			Set.of(USER_ID), LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-19"), null),
			WbsItemSource.MANUAL, 1L);
		ReflectionTestUtils.setField(task, "id", TASK_ID);
		ReflectionTestUtils.setField(task, "status", WbsTaskStatus.IN_PROGRESS);
		ReflectionTestUtils.setField(task, "progress", 60);
		final TaskDetail detail = new TaskDetail(task, Map.of(), null, false);
		final TaskDetailService service = mock(TaskDetailService.class);
		when(service.find(anyLong(), anyLong(), anyLong())).thenAnswer(invocation -> {
			if (TASK_ID.equals(invocation.getArgument(2, Long.class))) {
				return detail;
			}
			throw new CustomException(ErrorCode.WBS_TASK_NOT_FOUND);
		});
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