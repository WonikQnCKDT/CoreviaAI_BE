package org.wonik.coreviaai_be.domain.ai.assistant.tool.navigation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentNavigation;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class OpenRiskReportToolTest {

	private static final Long USER_ID = 4L;
	private static final Long PROJECT_ID = 7L;

	private final RiskDetectionQueryService riskDetectionQueryService = mock(RiskDetectionQueryService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final OpenRiskReportTool tool = new OpenRiskReportTool(riskDetectionQueryService, projectDataGuard);

	/** 기본은 프로젝트 데이터를 볼 수 있고 위험 분석 열람 권한이 있는 사용자. 실패 테스트만 바꾼다. */
	@BeforeEach
	void allow() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
		when(riskDetectionQueryService.findDelays(anyLong(), anyLong()))
			.thenReturn(new RiskDetectionListResponse(LocalDate.parse("2026-12-16"), List.of()));
	}

	@Test
	@DisplayName("권한이 있으면 리스크 보고서 이동 안내를 담고, 출처와 조회 표시는 남기지 않는다")
	void navigatesToRiskReport() {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.openRiskReport(PROJECT_ID, context(collector));

		assertThat(result).contains("\"opened\":true", "\"target\":\"RISK_REPORT\"", "\"projectId\":7");
		assertThat(collector.navigation()).isEqualTo(AgentNavigation.riskReport(PROJECT_ID));
		assertThat(collector.sources()).isEmpty();
		assertThat(collector.searched()).isFalse();
		verify(riskDetectionQueryService).findDelays(USER_ID, PROJECT_ID);
	}

	@Test
	@DisplayName("프로젝트 ID가 없거나 0이면 화면의 프로젝트를 쓰고, 화면에도 없으면 PROJECT_REQUIRED를 돌려준다")
	void usesScreenProject() {
		final ToolCallCollector onScreen = new ToolCallCollector();

		tool.openRiskReport(0L, contextOnProject(onScreen, 9L));

		assertThat(onScreen.navigation()).isEqualTo(AgentNavigation.riskReport(9L));
		final ToolCallCollector noProject = new ToolCallCollector();
		assertThat(tool.openRiskReport(null, context(noProject))).isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
		assertThat(noProject.navigation()).isNull();
	}

	@Test
	@DisplayName("이동 안내는 한 번만 담고, 두 번째 호출은 opened가 false이며 처음 안내를 유지한다")
	void keepsFirstNavigation() {
		final ToolCallCollector collector = new ToolCallCollector();
		tool.openRiskReport(PROJECT_ID, context(collector));

		final String second = tool.openRiskReport(8L, context(collector));

		assertThat(second).contains("\"opened\":false");
		assertThat(collector.navigation()).isEqualTo(AgentNavigation.riskReport(PROJECT_ID));
	}

	@Test
	@DisplayName("위험 분석 열람 권한 확인이 실패하면 오류 코드만 돌려주고 이동 안내를 담지 않는다")
	void doesNotNavigateWithoutAccess() {
		when(riskDetectionQueryService.findDelays(USER_ID, 8L)).thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		when(riskDetectionQueryService.findDelays(USER_ID, 9L)).thenThrow(new CustomException(ErrorCode.FEATURE_DISABLED));
		final ToolCallCollector collector = new ToolCallCollector();

		assertThat(tool.openRiskReport(8L, context(collector))).isEqualTo("{\"error\":\"PROJECT_NOT_FOUND\"}");
		assertThat(tool.openRiskReport(9L, context(collector))).isEqualTo("{\"error\":\"RISK_UNAVAILABLE\"}");
		assertThat(collector.navigation()).isNull();
	}

	@Test
	@DisplayName("프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)는 PROJECT_DATA_NOT_ALLOWED이고 아무것도 조회하지 않는다")
	void deniesSystemAdmin() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.openRiskReport(PROJECT_ID, context(collector));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		assertThat(collector.navigation()).isNull();
		verifyNoInteractions(riskDetectionQueryService);
	}

	@Test
	@DisplayName("권한 확인이 실패하면 RISK_UNAVAILABLE이고 아무것도 조회하지 않는다")
	void reportsGuardFailure() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));

		final String result = tool.openRiskReport(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"RISK_UNAVAILABLE\"}");
		verifyNoInteractions(riskDetectionQueryService);
	}

	@Test
	@DisplayName("질문자 정보가 없으면 UNAUTHORIZED를 돌려주고 아무것도 조회하지 않는다")
	void requiresUser() {
		final ToolCallCollector collector = new ToolCallCollector();
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, collector));

		assertThat(tool.openRiskReport(PROJECT_ID, noUser)).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		assertThat(collector.navigation()).isNull();
		verifyNoInteractions(riskDetectionQueryService, projectDataGuard);
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector));
	}

	private static ToolContext contextOnProject(final ToolCallCollector collector, final Long projectId) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector,
			ToolContextKeys.PROJECT_ID, projectId));
	}
}
