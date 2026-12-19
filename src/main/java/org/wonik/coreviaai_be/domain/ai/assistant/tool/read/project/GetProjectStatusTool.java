package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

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
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.IssueLine;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.MilestoneLine;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.TaskLine;
import org.wonik.coreviaai_be.domain.management.report.service.WeeklyReportService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 프로젝트 현황 도구(SCRUM-204, 05 설계 06번 draft_weekly_report와 09번 get_project_status를 합친 것).
 * 주간 리포트 화면과 같은 {@link WeeklyReportService#draft}로 기간별 현황을 읽는다.
 * <p>
 * 서비스가 PM 권한(PROJECT_PM_ONLY)과 기간 길이(31일 이내)를 확인하므로 이 도구는 PM만 쓸 수 있다.
 * 서비스를 부르기 전에 {@link ProjectDataGuard}로 시스템 관리자를 막는다(화면 API /api/projects/**와 같은 기준).
 * 모델이 날짜를 만들지 않도록 기간은 종류만 받고, 날짜 계산은 서버가 한국 시간(BusinessCalendar)으로 한다.
 * 진척률·건수는 서버가 센 값이다. 서비스의 초안 문장(draftText)은 참고용이며, 최종 보고서는 모델이 앞선 대화와 합쳐 쓴다.
 * 보고서를 저장하지 않는다(설계서: 저장 기능은 별도). 서비스는 감사 기록(AI_WEEKLY_REPORT_REQUESTED)만 남긴다.
 * 모델에는 업무·마일스톤·이슈 제목과 숫자만 보내고, 담당자·작성자 이름은 보내지 않는다(NFR-09).
 * 모델에 보내는 모든 문장(단계·제목·초안·요청)은 {@link AssistantTextMasker}로 민감정보를 가린다(SCRUM-114).
 * 사용자 화면에 나가는 출처 제목은 다른 조회 도구와 같이 가리지 않는다.
 * <p>
 * 보여 준 업무와 마일스톤은 출처(AgentSource)로 남긴다(NFR-10). "조회했음"(markSearched)은 표시하지 않는다.
 * 표시하면 출처가 없을 때 최종 답이 "관련 문서 없음"으로 바뀌는데, 현황은 업무가 0건이어도 숫자로 답할 수 있다.
 */
@Component
public class GetProjectStatusTool {

	static final int LIST_LIMIT = 4;
	static final int NAME_LENGTH = 40;
	static final int DRAFT_LENGTH = 800;
	static final int REQUEST_LIMIT = 3;
	static final int REQUEST_LENGTH = 100;
	static final int MAX_CUSTOM_DAYS = 31;

	private static final Pattern DATE_FORMAT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

	private final WeeklyReportService weeklyReportService;
	private final ProjectDataGuard projectDataGuard;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public GetProjectStatusTool(
		final WeeklyReportService weeklyReportService,
		final ProjectDataGuard projectDataGuard,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.weeklyReportService = weeklyReportService;
		this.projectDataGuard = projectDataGuard;
		this.clock = clock;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.GET_PROJECT_STATUS, description = """
		한 프로젝트의 기간별 현황을 서버가 센 숫자로 알려 줍니다. 주간·월간 보고서, "프로젝트 지금 상황 어때?" 같은 질문에 씁니다. 프로젝트 PM만 쓸 수 있습니다.
		전체 진척률, 현재 단계, 그 기간에 끝난 업무·진행 중인 업무·다음 7일 안에 마감인 업무, 마일스톤, 열린 이슈, 리스크 분석의 지연·병목·과부하 건수를 줍니다.
		진척률과 건수는 서버가 센 값이니 직접 계산하거나 바꾸지 말고 그대로 쓰세요. 항목 목록은 각각 일부(최대 4건)만 보여 주며 total이 실제 건수입니다(서버 상한 20).
		draftText는 서버가 만든 참고용 초안 문장입니다(없을 수 있음). 최종 보고서는 이 숫자와 앞선 대화(리스크 분석, 처리한 일정 변경)를 합쳐서 직접 쓰세요.
		riskCounts가 0이어도 분석이 없었을 수 있으니 '위험 없음'이라고 단정하지 마세요. 이 도구는 보고서를 저장하지 않습니다.
		projectId를 비우거나 0으로 보내면 현재 화면의 프로젝트를 씁니다. 프로젝트를 이름으로 말하면 먼저 search_projects로 ID를 찾으세요.
		period는 THIS_WEEK(기본, 월~일), LAST_WEEK, THIS_MONTH, LAST_MONTH, CUSTOM 중 하나이며 날짜는 한국 시간 기준입니다. CUSTOM은 from과 to(yyyy-MM-dd, 최대 31일)를 보냅니다.""")
	public String getProjectStatus(
		@ToolParam(description = "프로젝트 ID. 비우거나 0이면 현재 화면의 프로젝트", required = false) @Nullable final Long projectId,
		@ToolParam(description = "기간 종류: THIS_WEEK(기본), LAST_WEEK, THIS_MONTH, LAST_MONTH, CUSTOM", required = false) @Nullable final String period,
		@ToolParam(description = "CUSTOM일 때 시작 날짜(yyyy-MM-dd)", required = false) @Nullable final String from,
		@ToolParam(description = "CUSTOM일 때 종료 날짜(yyyy-MM-dd, 이 날짜 포함)", required = false) @Nullable final String to,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		final AuditActor actor = actor(toolContext);
		if (userId == null || actor == null) {
			return ToolResponses.error("UNAUTHORIZED");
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

		final WeeklyReportResponse report;
		try {
			report = weeklyReportService.draft(userId, target, range.from(), range.to(), actor);
		} catch (CustomException exception) {
			return ToolResponses.error(statusError(exception.getErrorCode()));
		}

		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		final Map<String, Object> summary = new LinkedHashMap<>();
		summary.put("progress", report.progress());
		summary.put("phaseName", report.phaseName() == null ? null : masker.mask(report.phaseName()));
		summary.put("doneThisWeek", taskSection(report.doneThisWeek(), collector));
		summary.put("inProgressThisWeek", taskSection(report.inProgressThisWeek(), collector));
		summary.put("nextWeek", taskSection(report.nextWeek(), collector));
		summary.put("milestones", milestoneSection(report.milestones(), collector));
		summary.put("issues", issueSection(report.issues()));
		final Map<String, Object> riskCounts = new LinkedHashMap<>();
		riskCounts.put("delay", report.delayCount());
		riskCounts.put("bottleneck", report.bottleneckCount());
		riskCounts.put("overload", report.overloadCount());
		summary.put("riskCounts", riskCounts);
		summary.put("worklogCount", report.worklogCount());
		summary.put("draftText",
			report.draftText() == null ? null : shorten(masker.mask(report.draftText().strip()), DRAFT_LENGTH));
		summary.put("requests", requests(report.requests()));

		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("projectId", target);
		meta.put("today", today.toString());
		meta.put("from", range.from().toString());
		meta.put("to", range.to().toString());
		return ToolResponses.ok(List.of(summary), meta);
	}

	private Map<String, Object> taskSection(final List<TaskLine> lines, final ToolCallCollector collector) {
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final TaskLine line : lines) {
			if (items.size() == LIST_LIMIT) {
				break;
			}
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("id", line.id());
			entry.put("name", shorten(masker.mask(line.name()), NAME_LENGTH));
			entry.put("progress", line.progress());
			entry.put("status", line.status());
			entry.put("endDate", line.endDate() == null ? null : line.endDate().toString());
			items.add(entry);
			collector.addSource(new AgentSource(AgentSourceType.TASK, line.id(), sourceTitle(line.name(), "업무"),
				null, line.endDate()));
		}
		return section(lines.size(), items);
	}

	private Map<String, Object> milestoneSection(final List<MilestoneLine> lines, final ToolCallCollector collector) {
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final MilestoneLine line : lines) {
			if (items.size() == LIST_LIMIT) {
				break;
			}
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("id", line.id());
			entry.put("name", shorten(masker.mask(line.name()), NAME_LENGTH));
			entry.put("date", line.date() == null ? null : line.date().toString());
			items.add(entry);
			collector.addSource(new AgentSource(AgentSourceType.MILESTONE, line.id(), sourceTitle(line.name(), "마일스톤"),
				null, line.date()));
		}
		return section(lines.size(), items);
	}

	/** 이슈는 출처 유형이 없어 출처로 남기지 않는다. 제목·심각도·상태만 보낸다. */
	private Map<String, Object> issueSection(final List<IssueLine> lines) {
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final IssueLine line : lines) {
			if (items.size() == LIST_LIMIT) {
				break;
			}
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("id", line.id());
			entry.put("title", shorten(masker.mask(line.title()), NAME_LENGTH));
			entry.put("severity", line.severity());
			entry.put("status", line.status());
			items.add(entry);
		}
		return section(lines.size(), items);
	}

	private static Map<String, Object> section(final int total, final List<Map<String, Object>> items) {
		final Map<String, Object> section = new LinkedHashMap<>();
		section.put("total", total);
		section.put("items", items);
		return section;
	}

	private List<String> requests(final @Nullable List<String> requests) {
		final List<String> result = new ArrayList<>();
		if (requests == null) {
			return result;
		}
		for (final String request : requests) {
			if (result.size() == REQUEST_LIMIT) {
				break;
			}
			if (request != null && !request.isBlank()) {
				result.add(shorten(masker.mask(request.strip()), REQUEST_LENGTH));
			}
		}
		return result;
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "STATUS_UNAVAILABLE";
		}
	}

	/** 챗봇을 연 화면의 프로젝트 ID. 권한의 근거가 아니며, 서비스가 볼 수 있는지 다시 확인한다. */
	private static @Nullable Long screenProjectId(final ToolContext toolContext) {
		final Object value = toolContext.getContext().get(ToolContextKeys.PROJECT_ID);
		return value instanceof Long id ? id : null;
	}

	private static @Nullable AuditActor actor(final @Nullable ToolContext toolContext) {
		if (toolContext == null) {
			return null;
		}
		final Object value = toolContext.getContext().get(ToolContextKeys.ACTOR);
		return value instanceof AuditActor actor ? actor : null;
	}

	/** 조회 실패는 모델이 다음 행동을 고를 수 있는 코드로만 알린다. 서비스 원문 메시지는 보내지 않는다. */
	private static String statusError(final ErrorCode code) {
		if (code == ErrorCode.PROJECT_PM_ONLY) {
			return "PM_ONLY";
		}
		if (code == ErrorCode.PROJECT_NOT_FOUND) {
			return "PROJECT_NOT_FOUND";
		}
		if (code == ErrorCode.PROJECT_ARCHIVED_READ_ONLY) {
			return "PROJECT_ARCHIVED";
		}
		if (code == ErrorCode.WEEKLY_REPORT_RANGE_INVALID) {
			return "INVALID_PERIOD";
		}
		return "STATUS_UNAVAILABLE";
	}

	private static String shorten(final @Nullable String text, final int length) {
		if (text == null) {
			return "";
		}
		return text.length() <= length ? text : text.substring(0, length);
	}

	/** 출처 제목은 비어 있을 수 없다. 이름이 비어 있으면 종류 이름을 대신 붙인다. */
	private static String sourceTitle(final @Nullable String name, final String fallback) {
		return name == null || name.isBlank() ? fallback : shorten(name.strip(), NAME_LENGTH);
	}

	/** 조회 기간. from·to는 한국 날짜이며 양끝을 포함한다. 서비스는 31일 이내만 받는다. */
	record DateRange(LocalDate from, LocalDate to) {

		static @Nullable DateRange of(
			final @Nullable String period,
			final @Nullable String from,
			final @Nullable String to,
			final LocalDate today
		) {
			final String kind = period == null || period.isBlank() ? "THIS_WEEK" : period.strip().toUpperCase(Locale.ROOT);
			return switch (kind) {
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