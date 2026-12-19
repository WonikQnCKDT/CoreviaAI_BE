package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.calendar;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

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
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.ProjectCalendarService;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.result.ProjectCalendarItem;
import org.wonik.coreviaai_be.domain.personal.schedule.service.CalendarService;
import org.wonik.coreviaai_be.domain.personal.schedule.service.result.CalendarItem;
import org.wonik.coreviaai_be.domain.personal.schedule.service.result.CalendarPage;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 일정 조회 도구(SCRUM-204). 두 캘린더 화면과 같은 서비스로 조회한다.
 * <ul>
 * <li>MY: 사이드바 '캘린더'. 본인 개인 일정과 본인에게 배정된 업무 기간({@link CalendarService}, FR-PSN-02)</li>
 * <li>PROJECT: 프로젝트 '업무 계획 › 캘린더'. 직접 등록한 프로젝트 일정과 그 프로젝트의 업무 기간({@link ProjectCalendarService})</li>
 * </ul>
 * 모델은 오늘 날짜를 모르므로 기간 종류만 받고, 날짜 계산은 서버가 한국 시간(BusinessCalendar)으로 한다.
 * 권한은 각 서비스가 화면과 같은 규칙으로 확인한다. 질문자 ID는 모델 인자가 아니라 서버 컨텍스트에서만 읽는다.
 * PROJECT는 서비스를 부르기 전에 {@link ProjectDataGuard}로 시스템 관리자를 막는다(화면 API /api/projects/**와 같은 기준).
 * 모델에는 제목·시각·업무 상태만 보낸다(NFR-09).
 */
@Component
public class SearchCalendarTool {

	static final int LIMIT = 15;
	static final int MAX_CUSTOM_DAYS = 31;
	static final int TITLE_LENGTH = 100;

	private static final String MY = "MY";
	private static final String PROJECT = "PROJECT";
	private static final Pattern DATE_FORMAT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

	private final CalendarService calendarService;
	private final ProjectCalendarService projectCalendarService;
	private final ProjectDataGuard projectDataGuard;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public SearchCalendarTool(
		final CalendarService calendarService,
		final ProjectCalendarService projectCalendarService,
		final ProjectDataGuard projectDataGuard,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.calendarService = calendarService;
		this.projectCalendarService = projectCalendarService;
		this.projectDataGuard = projectDataGuard;
		this.clock = clock;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_CALENDAR, description = """
		캘린더 일정을 기간으로 조회합니다. 할 일과 업무일지는 포함하지 않습니다.
		scope=MY(기본): 내 캘린더. 질문자 본인의 개인 일정과 본인에게 배정된 업무 기간입니다. 예: "이번 주 내 일정", "내일 뭐 있어?"
		scope=PROJECT: 프로젝트 캘린더. 프로젝트에 등록한 일정과 그 프로젝트 전체 업무 기간입니다. 예: "이 프로젝트 이번 달 일정", "팀 일정 알려줘". projectId를 비우면 현재 화면의 프로젝트를 씁니다.
		period는 TODAY, TOMORROW, THIS_WEEK(월~일), NEXT_WEEK, THIS_MONTH, CUSTOM 중 하나이며 날짜는 한국 시간 기준입니다.
		특정 요일이나 날짜를 물으면 그날을 포함하는 기간으로 조회하고, 결과의 today·weekday·from·to와 각 항목 날짜를 보고 그날만 골라 답하세요.
		CUSTOM일 때만 from과 to를 yyyy-MM-dd로 보내며 기간은 최대 31일입니다.""")
	public String searchCalendar(
		@ToolParam(description = "조회할 캘린더: MY(기본, 내 캘린더) 또는 PROJECT(프로젝트 캘린더)", required = false) @Nullable final String scope,
		@ToolParam(description = "기간 종류: TODAY, TOMORROW, THIS_WEEK, NEXT_WEEK, THIS_MONTH, CUSTOM") final String period,
		@ToolParam(description = "CUSTOM일 때 시작 날짜(yyyy-MM-dd)", required = false) @Nullable final String from,
		@ToolParam(description = "CUSTOM일 때 종료 날짜(yyyy-MM-dd, 이 날짜 포함)", required = false) @Nullable final String to,
		@ToolParam(description = "PROJECT일 때 프로젝트 ID. 비우거나 0이면 현재 화면의 프로젝트", required = false) @Nullable final Long projectId,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final String calendar = scope == null || scope.isBlank() ? MY : scope.strip().toUpperCase(Locale.ROOT);
		if (!MY.equals(calendar) && !PROJECT.equals(calendar)) {
			return ToolResponses.error("INVALID_SCOPE");
		}
		final LocalDate today = BusinessCalendar.today(clock);
		final DateRange range = DateRange.of(period, from, to, today);
		if (range == null) {
			return ToolResponses.error("INVALID_PERIOD");
		}
		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		if (PROJECT.equals(calendar)) {
			final String denied = projectDenied(userId);
			if (denied != null) {
				return ToolResponses.error(denied);
			}
			// 모델이 '지정 안 함'을 0으로 보내는 경우가 있어(의도 평가에서 확인) 0 이하도 비운 것으로 본다.
			final Long target = projectId != null && projectId > 0 ? projectId : screenProjectId(toolContext);
			if (target == null || target <= 0) {
				return ToolResponses.error("PROJECT_REQUIRED");
			}
			return searchProject(userId, target, range, today, collector);
		}
		return searchMine(userId, range, today, collector);
	}

	/** 사이드바 캘린더와 같은 범위: 본인 개인 일정(PERSONAL)과 본인 담당 업무(TASK). */
	private String searchMine(
		final Long userId,
		final DateRange range,
		final LocalDate today,
		final ToolCallCollector collector
	) {
		collector.markSearched();
		final CalendarPage page;
		try {
			page = calendarService.find(userId, range.startInstant(), range.endInstant(), 0, LIMIT);
		} catch (CustomException exception) {
			return ToolResponses.error("CALENDAR_UNAVAILABLE");
		}
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final CalendarItem item : page.items()) {
			final AgentSourceType type = myType(item.source());
			if (type == null) {
				continue;
			}
			final Map<String, Object> entry = entry(type, item.id(), item.title(), item.allDay(), item.startAt(), item.endAt());
			if (type == AgentSourceType.TASK) {
				entry.put("status", item.taskStatus());
				entry.put("progress", item.progress());
				entry.put("projectId", item.projectId());
			}
			items.add(entry);
			collector.addSource(new AgentSource(type, item.id(), item.title(), null, date(item.startAt())));
		}
		return ToolResponses.ok(items, meta(MY, today, range, page.hasNext()));
	}

	/** 프로젝트 캘린더와 같은 범위: 직접 등록한 일정(EVENT)과 프로젝트 업무 기간(TASK). 서비스가 전부 돌려주므로 여기서 자른다. */
	private String searchProject(
		final Long userId,
		final Long projectId,
		final DateRange range,
		final LocalDate today,
		final ToolCallCollector collector
	) {
		collector.markSearched();
		final List<ProjectCalendarItem> found;
		try {
			found = projectCalendarService.find(userId, projectId, range.startInstant(), range.endInstant());
		} catch (CustomException exception) {
			return ToolResponses.error(projectError(exception.getErrorCode()));
		}
		final List<Map<String, Object>> items = new ArrayList<>();
		boolean hasMore = false;
		for (final ProjectCalendarItem item : found) {
			final AgentSourceType type = projectType(item.source());
			if (type == null) {
				continue;
			}
			if (items.size() == LIMIT) {
				hasMore = true;
				break;
			}
			items.add(entry(type, item.id(), item.title(), item.allDay(), item.startAt(), item.endAt()));
			collector.addSource(new AgentSource(type, item.id(), item.title(), null, date(item.startAt())));
		}
		final Map<String, Object> meta = meta(PROJECT, today, range, hasMore);
		meta.put("projectId", projectId);
		return ToolResponses.ok(items, meta);
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "CALENDAR_UNAVAILABLE";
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
			return "PROJECT_CALENDAR_DISABLED";
		}
		if (code == ErrorCode.PROJECT_NOT_FOUND) {
			return "PROJECT_NOT_FOUND";
		}
		return "CALENDAR_UNAVAILABLE";
	}

	/** 내 캘린더의 source 값(PERSONAL·TASK)을 출처 종류로 바꾼다. 그 밖의 값은 계약 밖이므로 보내지 않는다. */
	private static @Nullable AgentSourceType myType(final String source) {
		if ("PERSONAL".equals(source)) {
			return AgentSourceType.PERSONAL_EVENT;
		}
		if ("TASK".equals(source)) {
			return AgentSourceType.TASK;
		}
		return null;
	}

	/** 프로젝트 캘린더의 source 값(EVENT·TASK)을 출처 종류로 바꾼다. 그 밖의 값은 보내지 않는다. */
	private static @Nullable AgentSourceType projectType(final String source) {
		if ("EVENT".equals(source)) {
			return AgentSourceType.PROJECT_EVENT;
		}
		if ("TASK".equals(source)) {
			return AgentSourceType.TASK;
		}
		return null;
	}

	private Map<String, Object> entry(
		final AgentSourceType type,
		final Long id,
		final String title,
		final boolean allDay,
		final Instant startAt,
		final Instant endAt
	) {
		final Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("kind", type.name());
		entry.put("id", id);
		entry.put("title", shorten(masker.mask(title)));
		entry.put("allDay", allDay);
		if (allDay) {
			entry.put("start", date(startAt).toString());
			entry.put("end", date(endAt.minusNanos(1)).toString());
		} else {
			entry.put("start", minutes(startAt));
			entry.put("end", minutes(endAt));
		}
		return entry;
	}

	private static Map<String, Object> meta(
		final String scope,
		final LocalDate today,
		final DateRange range,
		final boolean hasMore
	) {
		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("scope", scope);
		meta.put("today", today.toString());
		meta.put("weekday", today.getDayOfWeek().name());
		meta.put("from", range.from().toString());
		meta.put("to", range.to().toString());
		meta.put("hasMore", hasMore);
		return meta;
	}

	/** 한국 날짜. 종일 항목의 끝은 다음 날 0시로 저장되므로 호출부가 1나노초 전 시각을 넘겨 마지막 날을 구한다. */
	private static LocalDate date(final Instant instant) {
		return LocalDate.ofInstant(instant, BusinessCalendar.ZONE);
	}

	private static String minutes(final Instant instant) {
		return LocalDateTime.ofInstant(instant, BusinessCalendar.ZONE).truncatedTo(ChronoUnit.MINUTES).toString();
	}

	private static String shorten(final String title) {
		if (title == null) {
			return "";
		}
		return title.length() <= TITLE_LENGTH ? title : title.substring(0, TITLE_LENGTH);
	}

	/** 조회 기간. from·to는 한국 날짜이며 양끝을 포함한다. */
	record DateRange(LocalDate from, LocalDate to) {

		static @Nullable DateRange of(
			final @Nullable String period,
			final @Nullable String from,
			final @Nullable String to,
			final LocalDate today
		) {
			final String kind = period == null ? "" : period.strip().toUpperCase(Locale.ROOT);
			return switch (kind) {
				case "TODAY" -> new DateRange(today, today);
				case "TOMORROW" -> new DateRange(today.plusDays(1), today.plusDays(1));
				case "THIS_WEEK" -> week(today);
				case "NEXT_WEEK" -> week(today.plusWeeks(1));
				case "THIS_MONTH" -> new DateRange(today.withDayOfMonth(1), today.with(TemporalAdjusters.lastDayOfMonth()));
				case "CUSTOM" -> custom(from, to);
				default -> null;
			};
		}

		private static DateRange week(final LocalDate day) {
			final LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			return new DateRange(monday, monday.plusDays(6));
		}

		private static @Nullable DateRange custom(final @Nullable String from, final @Nullable String to) {
			final LocalDate start = parse(from);
			final LocalDate end = parse(to);
			if (start == null || end == null || start.isAfter(end)
				|| ChronoUnit.DAYS.between(start, end) + 1 > MAX_CUSTOM_DAYS) {
				return null;
			}
			return new DateRange(start, end);
		}

		/** yyyy-MM-dd만 받는다. 연도는 네 자리로 제한해 날짜 계산이 넘치지 않게 하고, 없는 날짜(2월 30일 등)는 거절한다. */
		private static @Nullable LocalDate parse(final @Nullable String value) {
			if (value == null) {
				return null;
			}
			final String stripped = value.strip();
			if (!DATE_FORMAT.matcher(stripped).matches()) {
				return null;
			}
			try {
				return LocalDate.parse(stripped);
			} catch (DateTimeParseException exception) {
				return null;
			}
		}

		Instant startInstant() {
			return from.atStartOfDay(BusinessCalendar.ZONE).toInstant();
		}

		Instant endInstant() {
			return to.plusDays(1).atStartOfDay(BusinessCalendar.ZONE).toInstant();
		}
	}
}
