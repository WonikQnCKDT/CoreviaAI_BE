package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.worklog;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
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
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.coreviaai_be.domain.management.worklog.service.WorklogTaskService;
import org.wonik.coreviaai_be.domain.management.worklog.service.result.WorklogTaskPage;
import org.wonik.coreviaai_be.domain.management.worklog.service.result.WorklogTaskResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 내 업무일지 조회 도구(SCRUM-204). 읽기만 하며 저장하거나 고치지 않는다.
 * <ul>
 * <li>일지 글: 질문자 본인의 일지만 {@link WorklogRepository}에서 사용자 ID로 조회한다. 남의 일지는 이 조건에서 나올 수 없다.</li>
 * <li>업무 기록: 일지에 적은 업무별 진행률·사용 시간은 화면과 같은 {@link WorklogTaskService#findOwned}로 읽는다.</li>
 * </ul>
 * 일지 글이 비어 있어도 업무 기록이 있는 날은 함께 돌려준다(textWritten=false). 업무 기록을 남기면 서버가 글 없는 일지 행을 만들기 때문이며, 이 날이 AI가 일지를 써 줘야 하는 날이다.
 * AI 요약 서비스(WorklogSummaryService)는 초안을 저장하므로 부르지 않는다. 요약은 모델이 이 결과로 답하면서 한다.
 * 모델은 오늘 날짜를 모르므로 기간 종류만 받고, 날짜 계산은 서버가 한국 시간(BusinessCalendar)으로 한다.
 * 질문자 ID는 모델 인자가 아니라 서버 컨텍스트에서만 읽는다. 모델에 보내는 글은 마스킹한다(SCRUM-114, NFR-09).
 * 출처 카드는 일지 한 건당 한 장이며 사용자에게 보이는 제목은 마스킹하지 않는다.
 */
@Component
public class SearchWorklogsTool {

	static final int LIMIT = 10;
	static final int MAX_CUSTOM_DAYS = 31;
	static final int TASK_RECORD_LIMIT = 10;
	static final int TASK_CONTENT_LENGTH = 100;

	private static final Pattern DATE_FORMAT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

	private final WorklogRepository worklogRepository;
	private final WorklogTaskService worklogTaskService;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public SearchWorklogsTool(
		final WorklogRepository worklogRepository,
		final WorklogTaskService worklogTaskService,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.worklogRepository = worklogRepository;
		this.worklogTaskService = worklogTaskService;
		this.clock = clock;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_WORKLOGS, description = """
		내 업무일지를 기간으로 조회합니다. 질문자 본인이 쓴 일지만 나오며 다른 사람의 일지는 볼 수 없습니다.
		일지 글과, 그날 일지에 적은 업무 기록(업무 번호·내용·진행률·사용 시간(분)·완료 여부)을 함께 돌려줍니다. 일정과 업무 자체는 포함하지 않습니다.
		예: "어제 내가 뭐 했지?", "지난주 업무일지 정리해줘", "이번 주 내 업무 내용으로 주간보고 초안 써줘"
		period는 TODAY, YESTERDAY, THIS_WEEK(월~일), LAST_WEEK, THIS_MONTH, LAST_MONTH, CUSTOM 중 하나이며 날짜는 한국 시간 기준입니다.
		CUSTOM일 때만 from과 to를 yyyy-MM-dd로 보내며 기간은 최대 31일입니다.
		query는 일지 안에서 찾을 말입니다. 특정 내용을 찾을 때만 쓰고, 기간 전체를 보려면 비워 두세요.
		일지를 쓰지 않은 날은 결과에 나오지 않습니다. 최근 일지 10건까지만 돌려주며 hasMore가 true면 더 있다는 뜻입니다.
		일지 글을 아직 쓰지 않았어도 그날 업무 기록이 있으면 결과에 나오며, 이때 content는 비어 있고 textWritten이 false입니다(query를 쓰면 글이 있는 일지만 나옵니다).
		"오늘 한 일로 업무일지 써줘"처럼 일지 작성을 부탁받으면 이 도구로 그날 기록을 읽고, 업무 기록(taskRecords)을 바탕으로 AI 초안임을 밝히며 쓰세요. 기록에 없는 일은 지어내지 마세요.
		이 도구는 읽기만 하며 업무일지를 저장하거나 고치지 않습니다.""")
	public String searchWorklogs(
		@ToolParam(description = "기간 종류: TODAY, YESTERDAY, THIS_WEEK, LAST_WEEK, THIS_MONTH, LAST_MONTH, CUSTOM") final String period,
		@ToolParam(description = "CUSTOM일 때 시작 날짜(yyyy-MM-dd)", required = false) @Nullable final String from,
		@ToolParam(description = "CUSTOM일 때 종료 날짜(yyyy-MM-dd, 이 날짜 포함)", required = false) @Nullable final String to,
		@ToolParam(description = "일지 안에서 찾을 말. 비우면 기간 안의 일지를 모두 봅니다", required = false) @Nullable final String query,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final LocalDate today = BusinessCalendar.today(clock);
		final DateRange range = DateRange.of(period, from, to, today);
		if (range == null) {
			return ToolResponses.error("INVALID_PERIOD");
		}
		// 모델이 '지정 안 함'을 빈 문자열로 보내는 경우가 있어 비어 있으면 거르지 않는다. 너무 긴 말만 거절한다.
		final boolean hasQuery = query != null && !query.isBlank();
		final String keyword = hasQuery ? ToolResponses.text(query) : null;
		if (hasQuery && keyword == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		collector.markSearched();
		final List<Worklog> matched = worklogRepository
			.findByUserIdAndLogDateBetweenOrderByLogDateAsc(userId, range.from(), range.to()).stream()
			.filter(log -> includes(userId, log, keyword))
			.toList();
		// 많으면 가장 최근 LIMIT건만 보여 주고, 날짜 순서는 그대로 둔다.
		final int skip = Math.max(0, matched.size() - LIMIT);
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final Worklog log : matched.subList(skip, matched.size())) {
			items.add(entry(userId, log));
			collector.addSource(new AgentSource(AgentSourceType.WORKLOG, log.getId(),
				log.getLogDate() + " 업무일지", null, log.getLogDate()));
		}
		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("today", today.toString());
		meta.put("weekday", today.getDayOfWeek().name());
		meta.put("from", range.from().toString());
		meta.put("to", range.to().toString());
		meta.put("hasMore", skip > 0);
		if (keyword != null) {
			meta.put("query", keyword);
		}
		return ToolResponses.ok(items, meta);
	}

	private Map<String, Object> entry(final Long userId, final Worklog log) {
		final Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("id", log.getId());
		entry.put("date", log.getLogDate().toString());
		if (log.getProjectId() != null) {
			entry.put("projectId", log.getProjectId());
		}
		final boolean written = hasText(log.getContent());
		entry.put("content", written ? ToolResponses.excerpt(masker.mask(log.getContent())) : "");
		if (!written) {
			entry.put("textWritten", false);
		}
		try {
			final WorklogTaskPage page = worklogTaskService.findOwned(userId, log.getLogDate(), 0, TASK_RECORD_LIMIT);
			final List<Map<String, Object>> records = new ArrayList<>();
			for (final WorklogTaskResult record : page.items()) {
				records.add(taskRecord(record));
			}
			entry.put("taskRecords", records);
			if (page.hasNext()) {
				entry.put("taskRecordsHasMore", true);
			}
		} catch (CustomException exception) {
			// 업무 기록을 못 읽어도 일지 글은 돌려준다. 모델이 '기록 없음'으로 오해하지 않도록 표시한다.
			entry.put("taskRecordsUnavailable", true);
		}
		return entry;
	}

	private Map<String, Object> taskRecord(final WorklogTaskResult record) {
		final Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("taskId", record.taskId());
		entry.put("content", shorten(masker.mask(record.content())));
		entry.put("progress", record.progress());
		entry.put("spentMinutes", record.spentMinutes());
		entry.put("completed", record.completed());
		return entry;
	}

	/**
	 * 결과에 담을 일지인지 정한다. 글이 있으면 담고(찾을 말이 있으면 글에 들어 있을 때만), 글이 비어 있어도 업무 기록이 있으면 담는다.
	 * 업무 기록을 남기면 서버가 그날 일지 행을 글 없이 만들기 때문에, 이런 날이 'AI가 일지를 써 줘야 하는 날'이다.
	 * 찾을 말이 있으면 글에서만 찾으므로 글이 빈 일지는 담지 않는다.
	 */
	private boolean includes(final Long userId, final Worklog log, final @Nullable String keyword) {
		if (hasText(log.getContent())) {
			return keyword == null || contains(log.getContent(), keyword);
		}
		return keyword == null && hasTaskRecords(userId, log);
	}

	private boolean hasTaskRecords(final Long userId, final Worklog log) {
		try {
			return !worklogTaskService.findOwned(userId, log.getLogDate(), 0, 1).items().isEmpty();
		} catch (CustomException exception) {
			return false;
		}
	}

	private static boolean hasText(final @Nullable String value) {
		return value != null && !value.isBlank();
	}

	private static boolean contains(final String content, final String keyword) {
		return content.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT));
	}

	private static String shorten(final String value) {
		if (value == null) {
			return "";
		}
		return value.length() <= TASK_CONTENT_LENGTH ? value : value.substring(0, TASK_CONTENT_LENGTH);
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
				case "YESTERDAY" -> new DateRange(today.minusDays(1), today.minusDays(1));
				case "THIS_WEEK" -> week(today);
				case "LAST_WEEK" -> week(today.minusWeeks(1));
				case "THIS_MONTH" -> month(today);
				case "LAST_MONTH" -> month(today.minusMonths(1));
				case "CUSTOM" -> custom(from, to);
				default -> null;
			};
		}

		private static DateRange week(final LocalDate day) {
			final LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			return new DateRange(monday, monday.plusDays(6));
		}

		private static DateRange month(final LocalDate day) {
			return new DateRange(day.withDayOfMonth(1), day.with(TemporalAdjusters.lastDayOfMonth()));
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
	}
}
