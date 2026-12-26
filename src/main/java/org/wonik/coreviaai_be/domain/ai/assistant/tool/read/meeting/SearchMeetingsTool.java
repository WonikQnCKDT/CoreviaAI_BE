package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.meeting;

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
import org.wonik.coreviaai_be.domain.feature.meeting.service.MeetingService;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingActionItemResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDecisionResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 회의록 조회 도구(SCRUM-204, 05 설계 21번). 회의록 화면과 같은 {@link MeetingService}로 조회한다.
 * <ul>
 * <li>검색: 서비스가 제목·본문·결정 사항·액션아이템에서 검색어를 찾는다. 날짜 필터는 없어서, 최신순으로 최대
 * {@value #MAX_PAGES}페이지를 읽고 한국 날짜(BusinessCalendar)로 서버에서 거른다.</li>
 * <li>상세: 거른 회의 중 최신 {@value #DETAIL_LIMIT}개까지 열어 결정 사항과 액션아이템을 모델에 준다.</li>
 * <li>본문: 검색어가 제목·결정 사항·액션아이템에 없고 본문에만 있을 때만 검색어 주변 {@value #EXCERPT_LENGTH}자를 준다.</li>
 * <li>크기: 도구 결과는 가드(ToolResultLimiter)가 4000자에서 자른다. 뒤가 잘려 나간 회의가 출처로만 남지 않도록,
 * 회의 항목의 합이 {@value #RESULT_BUDGET}자를 넘기 전까지만 담고 나머지는 hasMore로 알린다(첫 회의는 항상 담는다).</li>
 * </ul>
 * 담당자·작성자·참석자 이름은 모델에 보내지 않는다(NFR-09). 질문자 ID는 서버 컨텍스트에서만 읽는다.
 * 권한과 회의 기능 사용 여부는 서비스가 화면과 같은 규칙으로 확인하고, 그 전에 {@link ProjectDataGuard}로 시스템 관리자를 막는다.
 * <p>
 * 회의를 찾아도 "조회했음"({@code markSearched})을 표시하지 않는다. 표시하면 결과가 0건일 때 최종 답이
 * "관련 문서 없음"으로 바뀌기 때문이다. 결과에 담은 회의는 출처({@link AgentSourceType#MEETING})로 남긴다.
 */
@Component
public class SearchMeetingsTool {

	static final int PAGE_SIZE = CursorPageRequest.MAX_SIZE;
	static final int MAX_PAGES = 3;
	static final int DETAIL_LIMIT = 5;
	static final int MAX_DECISIONS = 8;
	static final int MAX_ACTION_ITEMS = 8;
	static final int TITLE_LENGTH = 100;
	static final int TEXT_LENGTH = 150;
	static final int EXCERPT_LENGTH = 300;
	static final int MAX_CUSTOM_DAYS = 366;
	/** 회의 항목 JSON 길이의 합. 메타(최대 약 350자)를 더해도 가드의 4000자 안에 들어오게 둔다. */
	static final int RESULT_BUDGET = 3200;

	private static final Pattern DATE_FORMAT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

	private final MeetingService meetingService;
	private final ProjectDataGuard projectDataGuard;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public SearchMeetingsTool(
		final MeetingService meetingService,
		final ProjectDataGuard projectDataGuard,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.meetingService = meetingService;
		this.projectDataGuard = projectDataGuard;
		this.clock = clock;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_MEETINGS, description = """
		프로젝트의 회의록을 검색어와 기간으로 찾아, 회의별 결정 사항과 액션아이템(할 일)을 알려 줍니다.
		예: "지난주 회의에서 뭐 결정했어?", "권한 정책 회의록 찾아줘", "12월 15일 회의 액션아이템", "이번 달 회의 목록".
		projectId를 비우거나 0으로 보내면 현재 화면의 프로젝트를 씁니다. 프로젝트를 이름으로 말하면 먼저 search_projects로 ID를 찾으세요.
		query는 회의 제목·결정 사항·액션아이템·본문에서 찾을 단어입니다. 특정 날짜나 기간만 묻는 질문이면 비워도 됩니다.
		period는 ANY(기본, 기간 제한 없음), THIS_WEEK(월~일), LAST_WEEK, THIS_MONTH, LAST_MONTH, CUSTOM 중 하나이며 날짜는 한국 시간 기준입니다.
		특정 날짜를 물으면 CUSTOM으로 from과 to에 그 날짜(yyyy-MM-dd)를 보냅니다. 어느 날짜인지 알 수 없으면 사용자에게 먼저 물어보세요.
		결과의 excerpt는 검색어가 회의 본문에만 있을 때 붙는 본문 일부입니다. 회의록의 담당자·작성자·참석자는 알려 주지 않습니다.
		이 결과에는 회의 본문이 없습니다. 회의록을 요약하거나 정리해 달라고 하면(노트로 저장할 때도), 결과의 id로 read_document(MEETING)를 불러 본문을 읽은 뒤 답하세요.
		결과가 없고 complete가 true면 이 회의 기능에는 그 조건의 회의록이 없다는 뜻입니다. '회의록' 태그를 붙여 프로젝트 노트로 올린 회의록일 수 있으니, 없다고 답하기 전에 search_project_notes로도 찾아 보세요. complete가 false나 hasMore가 true면 일부만 본 것이니 '전체'라고 말하지 말고, 더 보려면 검색어나 기간을 좁히라고 안내하세요.""")
	public String searchMeetings(
		@ToolParam(description = "프로젝트 ID. 비우거나 0이면 현재 화면의 프로젝트", required = false) @Nullable final Long projectId,
		@ToolParam(description = "회의록에서 찾을 단어. 날짜나 기간만 묻는 질문이면 비움", required = false) @Nullable final String query,
		@ToolParam(description = "기간 종류: ANY(기본), THIS_WEEK, LAST_WEEK, THIS_MONTH, LAST_MONTH, CUSTOM", required = false) @Nullable final String period,
		@ToolParam(description = "CUSTOM일 때 시작 날짜(yyyy-MM-dd)", required = false) @Nullable final String from,
		@ToolParam(description = "CUSTOM일 때 종료 날짜(yyyy-MM-dd, 이 날짜 포함)", required = false) @Nullable final String to,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final boolean noQuery = query == null || query.isBlank();
		final String keyword = noQuery ? "" : ToolResponses.text(query);
		if (keyword == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		final LocalDate today = BusinessCalendar.today(clock);
		final DateRange range = DateRange.of(period, from, to, today);
		if (range == null) {
			return ToolResponses.error("INVALID_PERIOD");
		}
		final String denied = projectDenied(userId);
		if (denied != null) {
			return ToolResponses.error(denied);
		}
		// 모델이 '지정 안 함'을 0으로 보내는 경우가 있어 0 이하도 비운 것으로 본다.
		final Long target = projectId != null && projectId > 0 ? projectId : screenProjectId(toolContext);
		if (target == null || target <= 0) {
			return ToolResponses.error("PROJECT_REQUIRED");
		}

		final String normalized = normalize(keyword);
		final List<MeetingSummaryResult> matched = new ArrayList<>();
		String cursor = null;
		boolean complete = false;
		try {
			for (int read = 0; read < MAX_PAGES; read++) {
				final CursorPage<MeetingSummaryResult> page = meetingService.findPage(userId, target, keyword, cursor, PAGE_SIZE);
				for (final MeetingSummaryResult meeting : page.items()) {
					if (range.contains(date(meeting.heldAt()))) {
						matched.add(meeting);
					}
				}
				if (!page.hasNext()) {
					complete = true;
					break;
				}
				// 최신순이므로 이 쪽의 가장 오래된 회의가 이미 기간 시작보다 앞이면 더 읽을 필요가 없다.
				final MeetingSummaryResult oldest = page.items().get(page.items().size() - 1);
				if (range.from() != null && date(oldest.heldAt()).isBefore(range.from())) {
					complete = true;
					break;
				}
				cursor = page.nextCursor();
			}
		} catch (CustomException exception) {
			return ToolResponses.error(meetingError(exception.getErrorCode()));
		}

		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		final List<Map<String, Object>> items = new ArrayList<>();
		final int candidates = Math.min(DETAIL_LIMIT, matched.size());
		int used = 0;
		for (int i = 0; i < candidates; i++) {
			final MeetingDetailResult detail;
			try {
				detail = meetingService.get(userId, target, matched.get(i).id());
			} catch (CustomException exception) {
				// 목록을 읽은 뒤 지워진 회의 등은 건너뛴다.
				continue;
			}
			final Map<String, Object> entry = entry(detail, normalized);
			final int size = ToolResponses.ok(List.of(entry)).length();
			if (!items.isEmpty() && used + size > RESULT_BUDGET) {
				break;
			}
			used += size;
			items.add(entry);
			collector.addSource(new AgentSource(AgentSourceType.MEETING, detail.id(), sourceTitle(detail.title()),
				null, date(detail.heldAt())));
		}
		if (items.isEmpty() && candidates > 0) {
			return ToolResponses.error("MEETINGS_UNAVAILABLE");
		}

		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("projectId", target);
		meta.put("query", noQuery ? null : masker.mask(keyword));
		meta.put("today", today.toString());
		meta.put("from", range.from() == null ? null : range.from().toString());
		meta.put("to", range.to() == null ? null : range.to().toString());
		meta.put("matched", matched.size());
		meta.put("hasMore", matched.size() > items.size() || !complete);
		meta.put("complete", complete);
		return ToolResponses.ok(items, meta);
	}

	private Map<String, Object> entry(final MeetingDetailResult detail, final String normalizedKeyword) {
		final AssistantTextMasker documentMasker = masker.forMeeting(detail);
		final Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("kind", AgentSourceType.MEETING.name());
		entry.put("id", detail.id());
		entry.put("title", shorten(documentMasker.mask(detail.title()), TITLE_LENGTH));
		entry.put("heldAt", LocalDateTime.ofInstant(detail.heldAt(), BusinessCalendar.ZONE)
			.truncatedTo(ChronoUnit.MINUTES).toString());

		final List<MeetingDecisionResult> decisions = detail.decisions() == null ? List.of() : detail.decisions();
		final List<String> decisionTexts = new ArrayList<>();
		for (final MeetingDecisionResult decision : decisions) {
			if (decisionTexts.size() == MAX_DECISIONS) {
				break;
			}
			decisionTexts.add(shorten(documentMasker.mask(decision.content()), TEXT_LENGTH));
		}
		entry.put("decisions", decisionTexts);
		entry.put("decisionsTruncated", decisions.size() > decisionTexts.size());

		final List<MeetingActionItemResult> actionItems = detail.actionItems() == null ? List.of() : detail.actionItems();
		final List<Map<String, Object>> actionTexts = new ArrayList<>();
		for (final MeetingActionItemResult item : actionItems) {
			if (actionTexts.size() == MAX_ACTION_ITEMS) {
				break;
			}
			// 담당자 이름·ID는 보내지 않는다(NFR-09).
			final Map<String, Object> action = new LinkedHashMap<>();
			action.put("content", shorten(documentMasker.mask(item.content()), TEXT_LENGTH));
			action.put("dueDate", item.dueDate() == null ? null : item.dueDate().toString());
			action.put("status", item.status() == null ? null : item.status().name());
			action.put("linkedTaskId", item.taskId());
			actionTexts.add(action);
		}
		entry.put("actionItems", actionTexts);
		entry.put("actionItemsTruncated", actionItems.size() > actionTexts.size());

		if (!normalizedKeyword.isEmpty() && !mentionedOutsideContent(detail, normalizedKeyword)) {
			final String excerpt = excerpt(documentMasker.mask(detail.content()), normalizedKeyword);
			if (excerpt != null) {
				entry.put("excerpt", excerpt);
			}
		}
		return entry;
	}

	/** 검색어가 제목·결정 사항·액션아이템 중 어디에든 있으면 true. 이때는 본문을 보내지 않는다. */
	private static boolean mentionedOutsideContent(final MeetingDetailResult detail, final String normalizedKeyword) {
		if (contains(detail.title(), normalizedKeyword)) {
			return true;
		}
		if (detail.decisions() != null) {
			for (final MeetingDecisionResult decision : detail.decisions()) {
				if (contains(decision.content(), normalizedKeyword)) {
					return true;
				}
			}
		}
		if (detail.actionItems() != null) {
			for (final MeetingActionItemResult item : detail.actionItems()) {
				if (contains(item.content(), normalizedKeyword)) {
					return true;
				}
			}
		}
		return false;
	}

	/** 본문에서 검색어가 처음 나온 곳 주변 {@value #EXCERPT_LENGTH}자. 줄바꿈은 공백 하나로 줄인다. 본문에 없으면 null. */
	static @Nullable String excerpt(final @Nullable String content, final String normalizedKeyword) {
		if (content == null || content.isBlank() || normalizedKeyword.isEmpty()) {
			return null;
		}
		final String lower = content.toLowerCase(Locale.ROOT);
		// 소문자로 바꾸면 길이가 달라지는 글자가 있으면 위치를 믿을 수 없어 본문을 보내지 않는다.
		final int index = lower.length() == content.length() ? lower.indexOf(normalizedKeyword) : -1;
		if (index < 0) {
			return null;
		}
		final int before = Math.max(0, (EXCERPT_LENGTH - normalizedKeyword.length()) / 2);
		final int end = Math.min(content.length(), Math.max(0, index - before) + EXCERPT_LENGTH);
		final int start = Math.max(0, end - EXCERPT_LENGTH);
		return content.substring(start, end).replaceAll("\\s+", " ").strip();
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "MEETINGS_UNAVAILABLE";
		}
	}

	/** 챗봇을 연 화면의 프로젝트 ID. 권한의 근거가 아니며, 조회 서비스가 볼 수 있는지 다시 확인한다. */
	private static @Nullable Long screenProjectId(final ToolContext toolContext) {
		final Object value = toolContext.getContext().get(ToolContextKeys.PROJECT_ID);
		return value instanceof Long id ? id : null;
	}

	/** 조회 실패는 모델이 다음 행동을 고를 수 있는 코드로만 알린다. 서비스 원문 메시지는 보내지 않는다. */
	private static String meetingError(final ErrorCode code) {
		if (code == ErrorCode.FEATURE_DISABLED) {
			return "MEETINGS_DISABLED";
		}
		if (code == ErrorCode.PROJECT_NOT_FOUND) {
			return "PROJECT_NOT_FOUND";
		}
		return "MEETINGS_UNAVAILABLE";
	}

	/** 서비스와 같은 기준(앞뒤 공백 제거, 소문자)으로 검색어를 비교용으로 바꾼다. */
	static String normalize(final String keyword) {
		return keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
	}

	private static boolean contains(final @Nullable String text, final String normalizedKeyword) {
		return text != null && text.toLowerCase(Locale.ROOT).contains(normalizedKeyword);
	}

	private static LocalDate date(final Instant instant) {
		return LocalDate.ofInstant(instant, BusinessCalendar.ZONE);
	}

	private static String shorten(final @Nullable String text, final int length) {
		if (text == null) {
			return "";
		}
		return text.length() <= length ? text : text.substring(0, length);
	}

	/** 출처 제목은 비어 있을 수 없다. 제목이 비어 있는 회의록은 이름을 대신 붙인다. */
	private static String sourceTitle(final @Nullable String title) {
		return title == null || title.isBlank() ? "회의록" : shorten(title.strip(), TITLE_LENGTH);
	}

	/** 조회 기간. from·to는 한국 날짜이며 양끝을 포함한다. 둘 다 null이면 기간 제한이 없다. */
	record DateRange(@Nullable LocalDate from, @Nullable LocalDate to) {

		static @Nullable DateRange of(
			final @Nullable String period,
			final @Nullable String from,
			final @Nullable String to,
			final LocalDate today
		) {
			final String kind = period == null || period.isBlank() ? "ANY" : period.strip().toUpperCase(Locale.ROOT);
			return switch (kind) {
				case "ANY" -> new DateRange(null, null);
				case "THIS_WEEK" -> week(today);
				case "LAST_WEEK" -> week(today.minusWeeks(1));
				case "THIS_MONTH" -> month(today);
				case "LAST_MONTH" -> month(today.minusMonths(1));
				case "CUSTOM" -> custom(from, to);
				default -> null;
			};
		}

		boolean contains(final LocalDate day) {
			return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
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

		/** yyyy-MM-dd만 받는다. 연도는 네 자리로 제한하고, 없는 날짜(2월 30일 등)는 거절한다. */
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
