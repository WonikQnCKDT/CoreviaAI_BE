package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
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
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 위험 대응 방안 추천 도구(SCRUM-204, 05 설계 18번 get_project_risks의 대응 방안 단계).
 * 위험 분석 화면의 대응 방안 API와 같은 서비스({@link RiskMitigationRecommendationService#recommend})로 읽는다.
 * <p>
 * 이 도구는 읽기만 한다. 대응 방안은 PM이 화면에서 직접 실행해 저장해 둔 '수동 분석' 결과를 기준으로,
 * 서버가 가상 시뮬레이션으로 계산한 순위다. 실제 업무·계획·분석 결과를 바꾸지 않는다(승인 전 데이터 변경 금지).
 * AI 설명을 만드는 {@code RiskMitigationExplanationService}는 LLM을 부르므로 이 도구에서 쓰지 않는다.
 * 점수·날짜·순위는 서버가 계산한 값이며, 모델이 직접 계산하거나 새 방안을 만들지 않도록 도구 설명에 적는다.
 * <p>
 * 권한은 서비스가 정한다(프로젝트 공개 범위와 위험 상세 열람 권한, WBS 기능 사용 여부).
 * 수동 분석 이력을 찾기 전에 {@link RiskDetectionQueryService#findDelays}로 같은 열람 권한을 먼저 확인한다.
 * 시스템 관리자는 {@link ProjectDataGuard}로 먼저 막는다.
 * 모델에는 방안 이름·대상 업무 이름·숫자만 보내고 담당자 이름은 보내지 않는다(NFR-09).
 * 업무 이름은 {@link AssistantTextMasker}로 민감정보를 가리고(SCRUM-114), 사용자 화면의 출처 제목은 가리지 않는다.
 * <p>
 * 대상 업무는 출처(AgentSource, TASK)로 남긴다(NFR-10). '조회했음'(markSearched)은 표시하지 않는다.
 * 표시하면 방안이 0건일 때 최종 답이 "관련 문서 없음"으로 바뀌는데, 방안이 없다는 것도 답이 될 수 있다.
 */
@Component
public class GetRiskRecommendationsTool {

	static final int RECOMMENDATION_LIMIT = 5;
	static final int NAME_LENGTH = 40;

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	private final RiskMitigationRecommendationService recommendationService;
	private final RiskDetectionQueryService riskDetectionQueryService;
	private final RiskSnapshotRepository snapshotRepository;
	private final ProjectDataGuard projectDataGuard;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public GetRiskRecommendationsTool(
		final RiskMitigationRecommendationService recommendationService,
		final RiskDetectionQueryService riskDetectionQueryService,
		final RiskSnapshotRepository snapshotRepository,
		final ProjectDataGuard projectDataGuard,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.recommendationService = recommendationService;
		this.riskDetectionQueryService = riskDetectionQueryService;
		this.snapshotRepository = snapshotRepository;
		this.projectDataGuard = projectDataGuard;
		this.clock = clock;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.GET_RISK_RECOMMENDATIONS, description = """
		한 프로젝트의 위험을 줄이는 대응 방안을 알려 줍니다. "어떻게 하면 위험을 줄일 수 있어?", "대응 방안 알려줘", "지연을 줄이려면 뭘 해야 해?" 같은 질문에 씁니다. 위험이 무엇인지 묻는 질문은 get_project_risks를 쓰세요.
		PM이 위험 분석 화면에서 직접 실행해 저장한 가장 최근 분석을 기준으로, 서버가 가상으로 계산해 효과가 확인된 방안만 순위대로 줍니다(최대 5건, total이 실제 건수). 실제 업무와 계획은 바뀌지 않으며, 적용할지는 사용자가 정합니다.
		analysis: 기준이 된 분석의 기준일(baseDate)·분석한 날(calculatedDate), 위험 점수(riskScore), 예상 종료일(projectExpectedEnd), 예상 지연 일수(projectDelayDays), 평가한 후보 수(evaluatedCount).
		recommendations: priority(1이 가장 먼저), title(방안 이름), kind(SUPPORT는 지원 인력 투입, ASSIGNEES는 담당자 재배정), targetName(대상 업무), scoreBefore·scoreAfter·scoreReduction(적용 전·후 위험 점수와 감소 폭), expectedEndBefore·expectedEndAfter(적용 전·후 예상 종료일), delayDaysBefore·delayDaysAfter(적용 전·후 예상 지연 일수).
		방안과 점수와 날짜는 서버가 계산한 값이니 직접 계산하거나 새 방안을 만들거나 바꾸지 말고 그대로 쓰세요. 답할 때 분석 기준일(baseDate)을 함께 알려 주세요. 분석 이후 업무가 바뀌었을 수 있습니다. 사람 이름은 말하지 마세요.
		recommendations가 비어 있으면 위험을 줄이는 효과가 확인된 방안이 없다는 뜻이니 그대로 알려 주세요.
		NO_MANUAL_ANALYSIS 오류는 PM이 위험 분석 화면에서 분석을 실행한 적이 없다는 뜻입니다. 방안을 지어내지 말고, PM이 위험 분석 화면에서 분석을 먼저 실행해야 한다고 알려 주세요.
		projectId를 비우거나 0으로 보내면 현재 화면의 프로젝트를 씁니다. 프로젝트를 이름으로 말하면 먼저 search_projects로 ID를 찾으세요.""")
	public String getRiskRecommendations(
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

		final RiskDetectionListResponse detections;
		final RiskSnapshot snapshot;
		final RecommendationView view;
		try {
			// 수동 분석 이력을 찾기 전에 프로젝트 열람·위험 상세 권한을 먼저 확인한다. 대상 업무 이름도 여기서 얻는다.
			detections = riskDetectionQueryService.findDelays(userId, target);
			snapshot = latestManualSnapshot(target);
			if (snapshot == null) {
				return ToolResponses.error("NO_MANUAL_ANALYSIS");
			}
			view = recommendationService.recommend(userId, target, snapshot.getId());
		} catch (CustomException exception) {
			return ToolResponses.error(riskError(exception.getErrorCode()));
		}

		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		final Map<Long, String> taskNames = taskNames(detections);
		final Map<String, Object> result = new LinkedHashMap<>();
		result.put("analysis", analysisSection(view, snapshot));
		result.put("recommendations", recommendationSection(view, taskNames, collector));
		result.put("total", view.recommendations() == null ? 0 : view.recommendations().size());

		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("projectId", target);
		meta.put("today", BusinessCalendar.today(clock).toString());
		return ToolResponses.ok(List.of(result), meta);
	}

	private @Nullable RiskSnapshot latestManualSnapshot(final Long projectId) {
		final List<RiskSnapshot> history = snapshotRepository.findManualAnalysisHistory(projectId, PageRequest.of(0, 1));
		return history == null || history.isEmpty() ? null : history.get(0);
	}

	private static Map<Long, String> taskNames(final RiskDetectionListResponse detections) {
		final Map<Long, String> names = new HashMap<>();
		for (final RiskDetectionListResponse.Item item : detections.items()) {
			if ("TASK".equals(item.targetType()) && item.targetId() != null && item.targetName() != null) {
				names.putIfAbsent(item.targetId(), item.targetName());
			}
		}
		return names;
	}

	private static Map<String, Object> analysisSection(final RecommendationView view, final RiskSnapshot snapshot) {
		final Map<String, Object> section = new LinkedHashMap<>();
		section.put("baseDate", date(view.baseDate()));
		section.put("calculatedDate", snapshot.getCalculatedAt() == null
			? null : snapshot.getCalculatedAt().atZone(KOREA).toLocalDate().toString());
		section.put("riskScore", view.riskScore());
		section.put("projectExpectedEnd", date(view.projectExpectedEnd()));
		section.put("projectDelayDays", view.projectDelayDays());
		section.put("scoreAvailable", view.scoreAvailable());
		section.put("evaluatedCount", view.evaluatedCount());
		return section;
	}

	/** 순위가 높은 순서로 최대 {@value #RECOMMENDATION_LIMIT}건만 보낸다. 대상 업무는 출처로 남긴다. */
	private List<Map<String, Object>> recommendationSection(
		final RecommendationView view,
		final Map<Long, String> taskNames,
		final ToolCallCollector collector
	) {
		final List<Map<String, Object>> items = new ArrayList<>();
		if (view.recommendations() == null) {
			return items;
		}
		final List<RankedResponse> ranked = new ArrayList<>(view.recommendations());
		ranked.sort(Comparator.comparingInt(RankedResponse::priority));
		final Set<Long> sourced = new HashSet<>();
		for (final RankedResponse response : ranked) {
			if (items.size() == RECOMMENDATION_LIMIT) {
				break;
			}
			final Assessment assessment = response.assessment();
			final Change change = assessment.candidate().changes().get(0);
			final String targetName = targetName(change, taskNames);
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("priority", response.priority());
			entry.put("title", shorten(assessment.candidate().title(), NAME_LENGTH * 2));
			entry.put("kind", change.type() == null ? null : change.type().name());
			entry.put("targetName", targetName);
			entry.put("scoreBefore", assessment.displayBeforeScore());
			entry.put("scoreAfter", assessment.displayAfterScore());
			entry.put("scoreReduction", assessment.displayRiskReduction());
			entry.put("expectedEndBefore", date(assessment.beforeExpectedEnd()));
			entry.put("expectedEndAfter", date(assessment.afterExpectedEnd()));
			entry.put("delayDaysBefore", assessment.beforeDelayDays());
			entry.put("delayDaysAfter", assessment.afterDelayDays());
			items.add(entry);
			addSource(collector, change, taskNames, sourced);
		}
		return items;
	}

	/** 대상 업무 이름. 지연 목록에 없는 업무는 이름을 모르므로 빈 문자열로 둔다. 모델에는 가린 이름만 보낸다. */
	private String targetName(final Change change, final Map<Long, String> taskNames) {
		final String name = change.taskId() != null && change.taskId() > 0 ? taskNames.get(change.taskId()) : change.taskName();
		return name == null ? "" : shorten(masker.mask(name), NAME_LENGTH);
	}

	/** 기존 업무가 대상인 방안만 출처로 남긴다. 같은 업무는 한 번만 남긴다. 이름을 모르면 종류 이름으로 남긴다. */
	private static void addSource(
		final ToolCallCollector collector,
		final Change change,
		final Map<Long, String> taskNames,
		final Set<Long> sourced
	) {
		final Long taskId = change.taskId();
		if (taskId == null || taskId <= 0 || !sourced.add(taskId)) {
			return;
		}
		collector.addSource(new AgentSource(AgentSourceType.TASK, taskId, sourceTitle(taskNames.get(taskId), "업무"), null, null));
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
