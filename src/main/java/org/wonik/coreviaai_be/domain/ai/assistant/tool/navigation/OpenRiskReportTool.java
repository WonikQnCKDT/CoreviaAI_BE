package org.wonik.coreviaai_be.domain.ai.assistant.tool.navigation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentNavigation;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 챗봇의 리스크 보고서 탭 이동 안내 도구(SCRUM-204, 시나리오 2-6).
 * 보고서를 만들거나 저장하지 않고, 화면이 보고서 탭으로 이동하도록 안내 값({@link AgentNavigation})만 수집함에 담는다.
 * <p>
 * 안내하기 전에 위험 분석 화면과 같은 열람 권한을 먼저 확인한다
 * ({@link RiskDetectionQueryService#findDelays}가 프로젝트 공개 범위·위험 상세 열람 권한·WBS 기능 사용 여부를 확인한다).
 * 권한이 없으면 이동 안내를 담지 않는다. 화면에서도 기존 보고서 API가 권한을 다시 확인한다.
 * 시스템 관리자는 {@link ProjectDataGuard}로 먼저 막는다.
 * 이 도구는 데이터를 읽어 답하지 않으므로 출처를 남기지 않고 '조회했음'(markSearched)도 표시하지 않는다.
 * 표시하면 출처가 없다는 이유로 최종 답이 "관련 문서 없음"으로 바뀌어 안내 문장이 사라진다.
 */
@Component
public class OpenRiskReportTool {

	private final RiskDetectionQueryService riskDetectionQueryService;
	private final ProjectDataGuard projectDataGuard;

	public OpenRiskReportTool(
		final RiskDetectionQueryService riskDetectionQueryService,
		final ProjectDataGuard projectDataGuard
	) {
		this.riskDetectionQueryService = riskDetectionQueryService;
		this.projectDataGuard = projectDataGuard;
	}

	@Tool(name = AgentToolNames.OPEN_RISK_REPORT, description = """
		한 프로젝트의 리스크 보고서 탭으로 사용자를 안내합니다. "리스크 보고서 만들어줘", "위험 보고서 작성해줘", "리스크 보고서 보여줘", "보고서 탭으로 가줘" 같은 요청에 씁니다.
		보고서를 챗봇이 직접 쓰거나 저장하지 않습니다. 이 도구를 부르면 화면이 해당 프로젝트의 리스크 보고서 탭으로 이동하며, 보고서는 그 탭에서 확인하고 만듭니다. 업무와 위험 분석 결과는 바뀌지 않습니다.
		위험의 내용을 묻는 질문은 get_project_risks, 위험을 줄이는 방법을 묻는 질문은 get_risk_recommendations를 쓰세요.
		이동 안내에 성공하면 opened가 true입니다. 이때는 "리스크 보고서 탭으로 이동합니다. 보고서는 그 탭에서 확인하고 만들 수 있어요."처럼 짧게 안내하고, 보고서 내용을 지어내지 마세요.
		오류가 나면 이동하지 않은 것이니 이동했다고 말하지 말고 오류에 맞게 알려 주세요. PROJECT_REQUIRED는 어느 프로젝트인지 알 수 없다는 뜻이니 프로젝트를 물어보세요.
		projectId를 비우거나 0으로 보내면 현재 화면의 프로젝트를 씁니다. 프로젝트를 이름으로 말하면 먼저 search_projects로 ID를 찾으세요.""")
	public String openRiskReport(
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

		try {
			// 이동을 안내하기 전에 위험 분석을 볼 수 있는 사용자인지 먼저 확인한다. 결과 값은 쓰지 않는다.
			riskDetectionQueryService.findDelays(userId, target);
		} catch (CustomException exception) {
			return ToolResponses.error(riskError(exception.getErrorCode()));
		}

		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		final boolean opened = collector.navigate(AgentNavigation.riskReport(target));

		final Map<String, Object> result = new LinkedHashMap<>();
		result.put("opened", opened);
		result.put("target", AgentNavigation.Target.RISK_REPORT.name());
		result.put("projectId", target);
		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("projectId", target);
		return ToolResponses.ok(List.of(result), meta);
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

	/** 실패는 모델이 다음 행동을 고를 수 있는 코드로만 알린다. 서비스 원문 메시지는 보내지 않는다. */
	private static String riskError(final ErrorCode code) {
		if (code == ErrorCode.PROJECT_NOT_FOUND) {
			return "PROJECT_NOT_FOUND";
		}
		return "RISK_UNAVAILABLE";
	}
}
