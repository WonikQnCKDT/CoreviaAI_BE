package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.task;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.personal.todo.service.TodoFeedService;
import org.wonik.coreviaai_be.domain.personal.todo.service.result.TodoItem;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.service.WbsTaskService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTreeNode;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 업무 조회 도구(SCRUM-204, 05 설계 03번). 두 화면과 같은 서비스로 조회한다.
 * <ul>
 * <li>MY: 사이드바 '할 일'(FR-PSN-01). 본인 개인 할 일과, 참여한 모든 프로젝트에서 본인이 담당인 미완료 업무({@link TodoFeedService}).
 * 같은 목록의 산출물 승인 요청은 업무가 아니므로 넣지 않고, 넣지 않았다는 사실을 결과에 표시한다.</li>
 * <li>PROJECT: 프로젝트 WBS(FR-WBS-01). 그 프로젝트의 작업과 하위작업 전체({@link WbsTaskService#findTree}).
 * 서비스를 부르기 전에 {@link ProjectDataGuard}로 시스템 관리자를 막는다(화면 API /api/projects/**와 같은 기준).</li>
 * </ul>
 * 마감 조건은 종류로만 받고 날짜는 서버가 한국 시간으로 계산한다. 지연은 FR-AIR-01과 같이 마감일이 오늘보다 앞선 미완료 항목이다.
 * 모델에는 제목·날짜·상태·진척률과 본인 담당 여부만 보내고, 담당자 이름·프로젝트 이름은 보내지 않는다(NFR-09).
 * 한 번에 15건까지 보내며, 조건에 맞는 항목을 모두 확인했는지(complete)를 함께 알려 일부만 보고 '전체'라고 답하지 않게 한다.
 */
@Component
public class SearchTasksTool {

	static final int LIMIT = 15;
	static final int TITLE_LENGTH = 100;
	/** MY에서 한 번에 읽는 할 일 수. 할 일 목록 API의 최대 페이지 크기와 같다. */
	static final int FEED_SIZE = CursorPageRequest.MAX_SIZE;
	/** '마감 임박' 정렬 기준 일수. 할 일 목록 API의 기본값과 같다. */
	static final int DUE_SOON_DAYS = 3;

	private static final String MY = "MY";
	private static final String PROJECT = "PROJECT";
	private static final Comparator<ProjectTask> BY_DUE = Comparator
		.comparing(ProjectTask::due, Comparator.nullsLast(Comparator.naturalOrder()))
		.thenComparing(ProjectTask::id);

	private final TodoFeedService todoFeedService;
	private final WbsTaskService wbsTaskService;
	private final ProjectDataGuard projectDataGuard;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public SearchTasksTool(
		final TodoFeedService todoFeedService,
		final WbsTaskService wbsTaskService,
		final ProjectDataGuard projectDataGuard,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.todoFeedService = todoFeedService;
		this.wbsTaskService = wbsTaskService;
		this.projectDataGuard = projectDataGuard;
		this.clock = clock;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_TASKS, description = """
		업무와 할 일을 조건으로 찾습니다. 회의 같은 일정은 search_calendar를 쓰세요.
		scope=MY(기본): 내 할 일 목록입니다. 내 개인 할 일(PERSONAL_TODO)과, 참여한 모든 프로젝트에서 내가 담당인 미완료 업무(TASK)입니다. 예: "내가 맡은 지연 업무 뭐야?", "이번 주 마감인 내 일". 진척률은 없고 산출물 승인 요청은 포함하지 않습니다. 진척률이 필요하면 해당 프로젝트를 scope=PROJECT, mineOnly=true로 조회하세요.
		scope=PROJECT: 한 프로젝트의 WBS 업무(작업·하위작업)입니다. 예: "이 프로젝트 지연된 업무", "검토 중인 업무", "이 프로젝트에서 내 업무 진척률". projectId를 비우면 현재 화면의 프로젝트를 씁니다. status와 mineOnly는 PROJECT에서만 씁니다.
		due는 마감일 조건입니다: ANY(기본), OVERDUE(마감이 지났는데 미완료), TODAY, THIS_WEEK(월~일), NEXT_WEEK, THIS_MONTH. 날짜는 한국 시간 기준입니다.
		결과의 complete가 false이거나 hasMore가 true면 일부만 본 것이니 '전체'라고 말하지 마세요.""")
	public String searchTasks(
		@ToolParam(description = "조회 범위: MY(기본, 내 할 일) 또는 PROJECT(프로젝트 WBS)", required = false) @Nullable final String scope,
		@ToolParam(description = "마감일 조건: ANY(기본), OVERDUE, TODAY, THIS_WEEK, NEXT_WEEK, THIS_MONTH", required = false) @Nullable final String due,
		@ToolParam(description = "PROJECT일 때 상태: OPEN(기본, 미완료), ALL, TODO, IN_PROGRESS, REVIEW, DONE", required = false) @Nullable final String status,
		@ToolParam(description = "PROJECT일 때 true면 내가 담당인 업무만", required = false) @Nullable final Boolean mineOnly,
		@ToolParam(description = "PROJECT일 때 프로젝트 ID. 비우거나 0이면 현재 화면의 프로젝트", required = false) @Nullable final Long projectId,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final String range = scope == null || scope.isBlank() ? MY : scope.strip().toUpperCase(Locale.ROOT);
		if (!MY.equals(range) && !PROJECT.equals(range)) {
			return ToolResponses.error("INVALID_SCOPE");
		}
		final LocalDate today = BusinessCalendar.today(clock);
		final DueFilter dueFilter = DueFilter.of(due, today);
		if (dueFilter == null) {
			return ToolResponses.error("INVALID_DUE");
		}
		final StatusFilter statusFilter = StatusFilter.of(status);
		if (statusFilter == null) {
			return ToolResponses.error("INVALID_STATUS");
		}
		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		if (MY.equals(range)) {
			// 내 할 일 목록은 원래 미완료만 담으므로 다른 상태 조건은 틀린 답이 된다. mineOnly는 MY에서 결과가 같아 무시한다.
			if (!statusFilter.isOpen()) {
				return ToolResponses.error("PROJECT_ONLY_FILTER");
			}
			return searchMine(userId, dueFilter, today, collector);
		}
		final String denied = projectDenied(userId);
		if (denied != null) {
			return ToolResponses.error(denied);
		}
		// 모델이 '지정 안 함'을 0으로 보내는 경우가 있어(의도 평가에서 확인) 0 이하도 비운 것으로 본다.
		final Long target = projectId != null && projectId > 0 ? projectId : screenProjectId(toolContext);
		if (target == null || target <= 0) {
			return ToolResponses.error("PROJECT_REQUIRED");
		}
		return searchProject(userId, target, dueFilter, statusFilter, Boolean.TRUE.equals(mineOnly), today, collector);
	}

	/** 사이드바 '할 일'과 같은 목록: 개인 할 일(PERSONAL)과 본인 담당 미완료 업무(TASK). 화면과 같은 순서(오늘·임박·지연·그 밖)를 유지한다. */
	private String searchMine(
		final Long userId,
		final DueFilter due,
		final LocalDate today,
		final ToolCallCollector collector
	) {
		collector.markSearched();
		final CursorPage<TodoItem> page;
		try {
			page = todoFeedService.findPage(userId, false, FEED_SIZE, DUE_SOON_DAYS, null);
		} catch (CustomException exception) {
			return ToolResponses.error("TASKS_UNAVAILABLE");
		}
		final List<Map<String, Object>> items = new ArrayList<>();
		boolean moreMatched = false;
		for (final TodoItem item : page.items()) {
			final AgentSourceType type = myType(item.source());
			if (type == null || !due.accepts(item.dueDate(), item.overdue())) {
				continue;
			}
			if (items.size() == LIMIT) {
				moreMatched = true;
				break;
			}
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("kind", type.name());
			entry.put("id", item.id());
			entry.put("title", shorten(masker.mask(item.title())));
			entry.put("due", text(item.dueDate()));
			entry.put("overdue", item.overdue());
			if (type == AgentSourceType.TASK) {
				entry.put("status", item.taskStatus());
				entry.put("projectId", item.projectId());
			}
			items.add(entry);
			addSource(collector, type, item.id(), item.title(), item.dueDate());
		}
		final Map<String, Object> meta = meta(MY, today, due);
		meta.put("hasMore", moreMatched || page.hasNext());
		meta.put("complete", !page.hasNext());
		meta.put("approvalRequestsIncluded", false);
		return ToolResponses.ok(items, meta);
	}

	/** 프로젝트 WBS의 작업·하위작업을 조건으로 거른다. 서비스가 트리 전체를 돌려주므로 조건에 맞는 수(matched)를 정확히 알 수 있다. */
	private String searchProject(
		final Long userId,
		final Long projectId,
		final DueFilter due,
		final StatusFilter status,
		final boolean mineOnly,
		final LocalDate today,
		final ToolCallCollector collector
	) {
		collector.markSearched();
		final List<WbsTreeNode> tree;
		try {
			tree = wbsTaskService.findTree(userId, projectId);
		} catch (CustomException exception) {
			return ToolResponses.error(projectError(exception.getErrorCode()));
		}
		final List<ProjectTask> matched = new ArrayList<>();
		for (final WbsTreeNode node : tree) {
			addIfMatched(node, userId, today, due, status, mineOnly, matched);
			for (final WbsTreeNode subtask : node.subtasks()) {
				addIfMatched(subtask, userId, today, due, status, mineOnly, matched);
			}
		}
		matched.sort(BY_DUE);
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final ProjectTask task : matched.subList(0, Math.min(LIMIT, matched.size()))) {
			items.add(task.toEntry(masker));
			addSource(collector, AgentSourceType.TASK, task.id(), task.title(), task.due());
		}
		final Map<String, Object> meta = meta(PROJECT, today, due);
		meta.put("projectId", projectId);
		meta.put("status", status.kind());
		meta.put("mineOnly", mineOnly);
		meta.put("matched", matched.size());
		meta.put("hasMore", matched.size() > items.size());
		meta.put("complete", true);
		return ToolResponses.ok(items, meta);
	}

	private static void addIfMatched(
		final WbsTreeNode node,
		final Long userId,
		final LocalDate today,
		final DueFilter due,
		final StatusFilter status,
		final boolean mineOnly,
		final List<ProjectTask> matched
	) {
		final WbsTask task = node.task();
		final WbsTaskStatus effective = effectiveStatus(node);
		final boolean overdue = task.getEndDate() != null && task.getEndDate().isBefore(today) && effective != WbsTaskStatus.DONE;
		final boolean mine = task.isAssignedTo(userId);
		if (!status.accepts(effective) || !due.accepts(task.getEndDate(), overdue) || (mineOnly && !mine)) {
			return;
		}
		matched.add(new ProjectTask(task.getId(), task.getName(), task.isSubtask(), task.getStartDate(), task.getEndDate(),
			effective, task.getProgress(), overdue, mine));
	}

	/** 하위작업이 있는 작업은 화면(FE wbsRules.deriveDisplayStatus)과 같이 하위작업 상태로 정한 상태를 쓴다. */
	private static WbsTaskStatus effectiveStatus(final WbsTreeNode node) {
		return WbsTaskStatus.deriveFromSubtasks(node.task().getStatus(),
			node.subtasks().stream().map(subtask -> subtask.task().getStatus()).toList());
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "TASKS_UNAVAILABLE";
		}
	}

	/** 챗봇을 연 화면의 프로젝트 ID. 권한의 근거가 아니며, 조회 서비스가 볼 수 있는지 다시 확인한다. */
	private static @Nullable Long screenProjectId(final ToolContext toolContext) {
		final Object value = toolContext.getContext().get(ToolContextKeys.PROJECT_ID);
		return value instanceof Long id ? id : null;
	}

	/** 프로젝트 조회 실패는 모델이 다음 행동을 고를 수 있는 코드로만 알린다. 서비스 원문 메시지는 보내지 않는다. */
	private static String projectError(final ErrorCode code) {
		if (code == ErrorCode.FEATURE_DISABLED) {
			return "PROJECT_TASKS_DISABLED";
		}
		if (code == ErrorCode.PROJECT_NOT_FOUND) {
			return "PROJECT_NOT_FOUND";
		}
		return "TASKS_UNAVAILABLE";
	}

	/** 할 일 목록의 source 값을 출처 종류로 바꾼다. 산출물 승인 요청(DELIVERABLE_APPROVAL) 등 그 밖의 값은 보내지 않는다. */
	private static @Nullable AgentSourceType myType(final String source) {
		if ("PERSONAL".equals(source)) {
			return AgentSourceType.PERSONAL_TODO;
		}
		if ("TASK".equals(source)) {
			return AgentSourceType.TASK;
		}
		return null;
	}

	/** 제목이 비어 있으면 출처를 만들 수 없으므로(AgentSource 규칙) 건너뛴다. */
	private static void addSource(
		final ToolCallCollector collector,
		final AgentSourceType type,
		final Long id,
		final @Nullable String title,
		final @Nullable LocalDate date
	) {
		if (id == null || id <= 0 || title == null || title.isBlank()) {
			return;
		}
		collector.addSource(new AgentSource(type, id, title, null, date));
	}

	private static Map<String, Object> meta(final String scope, final LocalDate today, final DueFilter due) {
		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("scope", scope);
		meta.put("today", today.toString());
		meta.put("weekday", today.getDayOfWeek().name());
		meta.put("due", due.kind());
		if (due.from() != null && due.to() != null) {
			meta.put("dueFrom", due.from().toString());
			meta.put("dueTo", due.to().toString());
		}
		return meta;
	}

	private static @Nullable String text(final @Nullable LocalDate date) {
		return date == null ? null : date.toString();
	}

	private static String shorten(final @Nullable String title) {
		if (title == null) {
			return "";
		}
		return title.length() <= TITLE_LENGTH ? title : title.substring(0, TITLE_LENGTH);
	}

	/** 조건에 맞은 프로젝트 업무 한 건. 담당자 이름은 담지 않고 본인 담당 여부만 담는다. */
	private record ProjectTask(
		Long id,
		String title,
		boolean subtask,
		@Nullable LocalDate start,
		@Nullable LocalDate due,
		WbsTaskStatus status,
		int progress,
		boolean overdue,
		boolean assignedToMe
	) {

		Map<String, Object> toEntry(final AssistantTextMasker masker) {
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("kind", AgentSourceType.TASK.name());
			entry.put("id", id);
			entry.put("title", shorten(masker.mask(title)));
			entry.put("subtask", subtask);
			entry.put("start", text(start));
			entry.put("due", text(due));
			entry.put("status", status.name());
			entry.put("progress", progress);
			entry.put("overdue", overdue);
			entry.put("assignedToMe", assignedToMe);
			return entry;
		}
	}

	/** 마감일 조건. ANY는 거르지 않고, OVERDUE는 지연 여부로, 나머지는 마감일이 from~to(한국 날짜, 양끝 포함) 안인지로 거른다. */
	record DueFilter(String kind, @Nullable LocalDate from, @Nullable LocalDate to) {

		static @Nullable DueFilter of(final @Nullable String due, final LocalDate today) {
			final String kind = due == null || due.isBlank() ? "ANY" : due.strip().toUpperCase(Locale.ROOT);
			return switch (kind) {
				case "ANY", "OVERDUE" -> new DueFilter(kind, null, null);
				case "TODAY" -> new DueFilter(kind, today, today);
				case "THIS_WEEK" -> week(kind, today);
				case "NEXT_WEEK" -> week(kind, today.plusWeeks(1));
				case "THIS_MONTH" -> new DueFilter(kind, today.withDayOfMonth(1), today.with(TemporalAdjusters.lastDayOfMonth()));
				default -> null;
			};
		}

		private static DueFilter week(final String kind, final LocalDate day) {
			final LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			return new DueFilter(kind, monday, monday.plusDays(6));
		}

		boolean accepts(final @Nullable LocalDate dueDate, final boolean overdue) {
			if ("ANY".equals(kind)) {
				return true;
			}
			if ("OVERDUE".equals(kind)) {
				return overdue;
			}
			return dueDate != null && from != null && to != null && !dueDate.isBefore(from) && !dueDate.isAfter(to);
		}
	}

	/** 상태 조건. OPEN은 완료(DONE)가 아닌 것, ALL은 전부, 그 밖은 그 상태만. */
	record StatusFilter(String kind) {

		static @Nullable StatusFilter of(final @Nullable String status) {
			final String kind = status == null || status.isBlank() ? "OPEN" : status.strip().toUpperCase(Locale.ROOT);
			if ("OPEN".equals(kind) || "ALL".equals(kind)) {
				return new StatusFilter(kind);
			}
			for (final WbsTaskStatus value : WbsTaskStatus.values()) {
				if (value.name().equals(kind)) {
					return new StatusFilter(kind);
				}
			}
			return null;
		}

		boolean isOpen() {
			return "OPEN".equals(kind);
		}

		boolean accepts(final WbsTaskStatus status) {
			return switch (kind) {
				case "OPEN" -> status != WbsTaskStatus.DONE;
				case "ALL" -> true;
				default -> status.name().equals(kind);
			};
		}
	}
}
