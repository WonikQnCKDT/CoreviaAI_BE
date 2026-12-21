package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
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
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDashboardSummary;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScoreQueryService;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 프로젝트 위험 분석 조회 도구(SCRUM-204, 05 설계 18번 get_project_risks).
 * 위험 분석 화면이 보여 주는 점수·원인·영향을 같은 서비스({@link RiskScoreQueryService}, {@link RiskDetectionQueryService})로 읽는다.
 * <p>
 * 이 도구는 읽기만 한다. 위험 분석을 새로 돌리거나 결과를 저장하지 않는다(승인 전 데이터 변경 금지).
 * 점수·건수·날짜는 서버가 이미 계산해 둔 값이며, 모델이 직접 계산하거나 바꾸지 않도록 도구 설명에 적는다.
 * 프로젝트 구성원이면 누구나 볼 수 있다. 상세 범위(과부하 인원 등)는 서비스가 계정 종류에 따라 줄이며,
 * 줄어든 값은 null로 오므로 "제한됨"(detailRestricted)으로 알린다. 시스템 관리자는 {@link ProjectDataGuard}로 먼저 막는다.
 * 모델에는 업무·마일스톤 이름과 숫자만 보내고 담당자 이름은 보내지 않는다(NFR-09).
 * 이름은 {@link AssistantTextMasker}로 민감정보를 가리고(SCRUM-114), 사용자 화면의 출처 제목은 가리지 않는다.
 * <p>
 * 원인으로 보여 준 업무·마일스톤은 출처(AgentSource)로 남긴다(NFR-10). 위험 점수에는 맞는 출처 종류가 없어 남기지 않는다.
 * "조회했음"(markSearched)은 표시하지 않는다. 표시하면 출처가 없을 때 최종 답이 "관련 문서 없음"으로 바뀌는데,
 * 위험 점수는 원인 업무가 0건이어도 숫자로 답할 수 있다.
 * <p>
 * 대응 방안 추천은 수동 분석 결과가 있어야 해서 다음 커밋에서 더한다.
 */
@Component
public class GetProjectRisksTool {

	static final int DELAY_LIMIT = 5;
	static final int NAME_LENGTH = 40;

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	private final RiskScoreQueryService riskScoreQueryService;
	private final RiskDetectionQueryService riskDetectionQueryService;
	private final ProjectDataGuard projectDataGuard;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public GetProjectRisksTool(
		final RiskScoreQueryService riskScoreQueryService,
		final RiskDetectionQueryService riskDetectionQueryService,
		final ProjectDataGuard projectDataGuard,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.riskScoreQueryService = riskScoreQueryService;
		this.riskDetectionQueryService = riskDetectionQueryService;
		this.projectDataGuard = projectDataGuard;
		this.clock = clock;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.GET_PROJECT_RISKS, description = """
		한 프로젝트의 위험 분석 결과를 알려 줍니다. "지금 프로젝트 위험해?", "왜 위험해?", "일정에 어떤 영향이 있어?" 같은 질문에 씁니다. 프로젝트 구성원이면 쓸 수 있습니다.
		가장 최근 분석 결과를 읽으며, 새로 분석하거나 저장하지 않습니다.
		summary: 위험 점수(riskScore)와 분석 기준일(baseDate)·분석 시각(calculatedDate), 업무 수(taskCount), 지연 발생(delayOccurred)·지연 위험(delayRisk)·진척 부진(progressBehind)·정상(normal)·완료(completed) 건수, 과부하 인원(overloadedCount).
		impact: 프로젝트 종료일 영향(projectEndImpact)·마일스톤 영향(milestoneImpact)·후속 업무 영향(successorImpact) 건수, 계획 종료일(plannedEnd)·예상 종료일(expectedEnd)·예상 지연 일수(projectDelayDays).
		delays: 지연 원인이 된 업무·마일스톤입니다(최대 5건, total이 실제 건수). reasonCode는 OVERDUE(마감 초과), PROGRESS_BEHIND(진척 부진), PREDECESSOR_DELAY(선행 업무 지연), MILESTONE_AT_RISK(마일스톤 위험)이고, impactDays는 영향 일수입니다.
		점수와 건수와 날짜는 서버가 계산한 값이니 직접 계산하거나 바꾸지 말고 그대로 쓰세요. 답할 때 분석 기준일(baseDate)을 함께 알려 주세요. 분석이 오래됐을 수 있습니다.
		detailRestricted가 true이면 이 계정에는 일부 상세 항목이 제공되지 않는다는 뜻이니 그 항목은 말하지 마세요.
		NO_ANALYSIS 오류는 아직 위험 분석을 한 번도 하지 않았다는 뜻입니다. '위험 없음'이라고 하지 말고 분석이 필요하다고 알려 주세요.
		projectId를 비우거나 0으로 보내면 현재 화면의 프로젝트를 씁니다. 프로젝트를 이름으로 말하면 먼저 search_projects로 ID를 찾으세요.""")
	public String getProjectRisks(
		@ToolParam(description = "프로젝트 ID. 비우거나 0이면 현재 화면의 프로젝트", required = false) @Nullable final Long projectId,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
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

		final RiskScoreResponse score;
		final RiskDetectionListResponse detections;
		try {
			score = riskScoreQueryService.find(userId, target, null, false);
			if (score == null || score.summary() == null) {
				return ToolResponses.error("NO_ANALYSIS");
			}
			detections = riskDetectionQueryService.findDelays(userId, target);
		} catch (CustomException exception) {
			return ToolResponses.error(riskError(exception.getErrorCode()));
		}

		final RiskDashboardSummary summary = score.summary();
		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		final Map<String, Object> result = new LinkedHashMap<>();
		result.put("summary", summarySection(score, summary));
		result.put("impact", impactSection(summary));
		result.put("delays", delaySection(detections, collector));
		result.put("detailRestricted", summary.overloadedCount() == null);

		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("projectId", target);
		meta.put("today", BusinessCalendar.today(clock).toString());
		return ToolResponses.ok(List.of(result), meta);
	}

	private static Map<String, Object> summarySection(final RiskScoreResponse score, final RiskDashboardSummary summary) {
		final Map<String, Object> section = new LinkedHashMap<>();
		section.put("riskScore", score.riskScore());
		section.put("baseDate", date(summary.baseDate()));
		section.put("calculatedDate", summary.calculatedAt() == null
			? null : summary.calculatedAt().atZone(KOREA).toLocalDate().toString());
		section.put("taskCount", summary.taskCount());
		section.put("delayOccurred", summary.delayOccurred());
		section.put("delayRisk", summary.delayRisk());
		section.put("progressBehind", summary.progressBehind());
		section.put("normal", summary.normal());
		section.put("completed", summary.completed());
		section.put("overloadedCount", summary.overloadedCount());
		return section;
	}

	private static Map<String, Object> impactSection(final RiskDashboardSummary summary) {
		final Map<String, Object> section = new LinkedHashMap<>();
		section.put("projectEndImpact", summary.projectEndImpact());
		section.put("milestoneImpact", summary.milestoneImpact());
		section.put("successorImpact", summary.successorImpact());
		section.put("plannedEnd", date(summary.plannedEnd()));
		section.put("expectedEnd", date(summary.expectedEnd()));
		section.put("projectDelayDays", summary.projectDelayDays());
		return section;
	}

	/** 영향 일수가 큰 순서로 최대 {@value #DELAY_LIMIT}건만 보낸다. 보여 준 업무·마일스톤은 출처로 남긴다. */
	private Map<String, Object> delaySection(final RiskDetectionListResponse detections, final ToolCallCollector collector) {
		final List<RiskDetectionListResponse.Item> sorted = new ArrayList<>(detections.items());
		sorted.sort(Comparator.comparing(RiskDetectionListResponse.Item::impactDays,
			Comparator.nullsLast(Comparator.reverseOrder())));
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final RiskDetectionListResponse.Item item : sorted) {
			if (items.size() == DELAY_LIMIT) {
				break;
			}
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("targetType", item.targetType());
			entry.put("name", item.targetName() == null ? "" : shorten(masker.mask(item.targetName()), NAME_LENGTH));
			entry.put("reasonCode", item.reasonCode());
			entry.put("impactDays", item.impactDays());
			items.add(entry);
			addSource(collector, item);
		}
		final Map<String, Object> section = new LinkedHashMap<>();
		section.put("runDate", date(detections.runDate()));
		section.put("total", detections.items().size());
		section.put("items", items);
		return section;
	}

	/** 업무·마일스톤만 출처로 남긴다. 서비스가 이름을 못 찾은 항목(삭제됨 등)도 ID는 유효하므로 종류 이름으로 남긴다. */
	private static void addSource(final ToolCallCollector collector, final RiskDetectionListResponse.Item item) {
		if (item.targetId() == null || item.targetId() <= 0) {
			return;
		}
		if ("TASK".equals(item.targetType())) {
			collector.addSource(new AgentSource(AgentSourceType.TASK, item.targetId(),
				sourceTitle(item.targetName(), "업무"), null, null));
		} else if ("MILESTONE".equals(item.targetType())) {
			collector.addSource(new AgentSource(AgentSourceType.MILESTONE, item.targetId(),
				sourceTitle(item.targetName(), "마일스톤"), null, null));
		}
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "RISK_UNAVAILABLE";
		}
	}

	/** 챗봇을 연 화면의 프로젝트 ID. 권한의 근거가 아니며, 서비스가 볼 수 있는지 다시 확인한다. */
	private static @Nullable Long screenProjectId(final ToolContext toolContext) {
		final Object value = toolContext.getContext().get(ToolContextKeys.PROJECT_ID);
		return value instanceof Long id ? id : null;
	}

	/** 조회 실패는 모델이 다음 행동을 고를 수 있는 코드로만 알린다. 서비스 원문 메시지는 보내지 않는다. */
	private static String riskError(final ErrorCode code) {
		if (code == ErrorCode.PROJECT_NOT_FOUND) {
			return "PROJECT_NOT_FOUND";
		}
		return "RISK_UNAVAILABLE";
	}

	private static @Nullable String date(final @Nullable LocalDate value) {
		return value == null ? null : value.toString();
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
}   