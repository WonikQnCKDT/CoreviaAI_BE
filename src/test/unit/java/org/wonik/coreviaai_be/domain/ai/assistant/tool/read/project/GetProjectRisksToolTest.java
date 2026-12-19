package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDashboardSummary;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScoreQueryService;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class GetProjectRisksToolTest {

	private static final Long USER_ID = 4L;
	private static final Long PROJECT_ID = 7L;
	/** 2026-12-17(목) 12:00 한국 시간. */
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");
	/** 한국 시간으로 2026-12-17 00:30. UTC 날짜(12/16)와 달라 한국 날짜로 바뀌는지 확인할 수 있다. */
	private static final Instant CALCULATED_AT = Instant.parse("2026-12-16T15:30:00Z");

	private final RiskScoreQueryService riskScoreQueryService = mock(RiskScoreQueryService.class);
	private final RiskDetectionQueryService riskDetectionQueryService = mock(RiskDetectionQueryService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final GetProjectRisksTool tool =
		new GetProjectRisksTool(riskScoreQueryService, riskDetectionQueryService, projectDataGuard,
			Clock.fixed(NOW, ZoneOffset.UTC), new AssistantTextMasker(""));

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자. 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	@Test
	@DisplayName("서버가 센 점수·건수·영향·날짜와 지연 원인을 보내고, 원인 업무·마일스톤을 출처로 남긴다")
	void sendsRisksAndSources() {
		returnsScore(PROJECT_ID, summary(25L));
		returnsDelays(PROJECT_ID, List.of(
			delay(1L, "OVERDUE", "TASK", 11L, "권한 체계 설계", 6),
			delay(2L, "MILESTONE_AT_RISK", "MILESTONE", 21L, "1차 오픈", 3)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectRisks(PROJECT_ID, context(collector));

		verify(riskScoreQueryService).find(USER_ID, PROJECT_ID, null, false);
		assertThat(result)
			.contains("\"projectId\":7", "\"today\":\"2026-12-17\"")
			.contains("\"riskScore\":72", "\"baseDate\":\"2026-12-16\"", "\"calculatedDate\":\"2026-12-17\"")
			.contains("\"taskCount\":30", "\"delayOccurred\":4", "\"delayRisk\":3", "\"progressBehind\":2",
				"\"normal\":15", "\"completed\":6", "\"overloadedCount\":25")
			.contains("\"projectEndImpact\":1", "\"milestoneImpact\":2", "\"successorImpact\":5",
				"\"plannedEnd\":\"2026-12-31\"", "\"expectedEnd\":\"2027-01-06\"", "\"projectDelayDays\":6")
			.contains("\"runDate\":\"2026-12-16\"", "\"total\":2")
			.contains("{\"targetType\":\"TASK\",\"name\":\"권한 체계 설계\",\"reasonCode\":\"OVERDUE\",\"impactDays\":6}")
			.contains("{\"targetType\":\"MILESTONE\",\"name\":\"1차 오픈\",\"reasonCode\":\"MILESTONE_AT_RISK\",\"impactDays\":3}")
			.contains("\"detailRestricted\":false");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.TASK, 11L, "권한 체계 설계", null, null),
			new AgentSource(AgentSourceType.MILESTONE, 21L, "1차 오픈", null, null));
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("지연 원인은 영향 일수가 큰 순서로 5건까지만 보내고(없는 값은 맨 뒤), 보낸 것만 출처로 남긴다")
	void sortsAndCapsDelays() {
		final List<RiskDetectionListResponse.Item> many = new ArrayList<>();
		for (long id = 1; id <= 6; id++) {
			many.add(delay(id, "OVERDUE", "TASK", 100 + id, "업무 " + id, (int) id));
		}
		many.add(delay(7L, "OVERDUE", "TASK", 107L, "영향 미정", null));
		returnsScore(PROJECT_ID, summary(0L));
		returnsDelays(PROJECT_ID, many);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectRisks(PROJECT_ID, context(collector));

		assertThat(result).contains("\"total\":7");
		assertThat(result.indexOf("업무 6")).isLessThan(result.indexOf("업무 5"));
		assertThat(result.indexOf("업무 5")).isLessThan(result.indexOf("업무 2"));
		assertThat(result).doesNotContain("업무 1\"", "영향 미정");
		assertThat(collector.sources()).hasSize(GetProjectRisksTool.DELAY_LIMIT);
	}

	@Test
	@DisplayName("모델에 보내는 이름에서 공정·담당자·고객 정보를 가리고, 출처 제목은 그대로 둔다")
	void masksNamesSentToModel() {
		returnsScore(PROJECT_ID, summary(0L));
		returnsDelays(PROJECT_ID, List.of(
			delay(1L, "OVERDUE", "TASK", 11L, "공정명: 가상공정", 6),
			delay(2L, "MILESTONE_AT_RISK", "MILESTONE", 21L, "고객사: 가상고객", 3)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectRisks(PROJECT_ID, context(collector));

		assertThat(result)
			.contains("공정명: ****", "고객사: ****")
			.doesNotContain("가상공정", "가상고객");
		assertThat(collector.sources()).first()
			.isEqualTo(new AgentSource(AgentSourceType.TASK, 11L, "공정명: 가상공정", null, null));
	}

	@Test
	@DisplayName("이름이 긴 항목은 40자까지만 보낸다")
	void shortensLongNames() {
		returnsScore(PROJECT_ID, summary(0L));
		returnsDelays(PROJECT_ID, List.of(delay(1L, "OVERDUE", "TASK", 11L, "가".repeat(60), 2)));

		final String result = tool.getProjectRisks(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).contains("\"name\":\"" + "가".repeat(GetProjectRisksTool.NAME_LENGTH) + "\"")
			.doesNotContain("가".repeat(GetProjectRisksTool.NAME_LENGTH + 1));
	}

	@Test
	@DisplayName("이름을 못 찾은 항목은 이름을 비우고, 출처 제목은 종류 이름으로 대신하며, 업무·마일스톤이 아닌 대상은 출처로 남기지 않는다")
	void handlesUnnamedAndOtherTargets() {
		returnsScore(PROJECT_ID, summary(0L));
		returnsDelays(PROJECT_ID, List.of(
			delay(1L, "OVERDUE", "TASK", 11L, null, 5),
			delay(2L, "NO_ASSIGNEE", "USER", 31L, "누군가", 4)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectRisks(PROJECT_ID, context(collector));

		assertThat(result).contains("{\"targetType\":\"TASK\",\"name\":\"\",\"reasonCode\":\"OVERDUE\",\"impactDays\":5}");
		assertThat(collector.sources())
			.containsExactly(new AgentSource(AgentSourceType.TASK, 11L, "업무", null, null));
	}

	@Test
	@DisplayName("지연 감지 결과가 없으면 total 0과 빈 목록을 보내고, 출처는 남기지 않는다")
	void sendsEmptyDelays() {
		returnsScore(PROJECT_ID, summary(0L));
		returnsDelays(PROJECT_ID, List.of());
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectRisks(PROJECT_ID, context(collector));

		assertThat(result).contains("\"delays\":{\"runDate\":\"2026-12-16\",\"total\":0,\"items\":[]}");
		assertThat(collector.sources()).isEmpty();
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("분석 결과가 한 번도 없으면 NO_ANALYSIS를 돌려주고 지연 감지는 조회하지 않는다")
	void reportsNoAnalysis() {
		when(riskScoreQueryService.find(eq(USER_ID), eq(PROJECT_ID), isNull(), eq(false))).thenReturn(null);

		final String result = tool.getProjectRisks(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"NO_ANALYSIS\"}");
		verifyNoInteractions(riskDetectionQueryService);
	}

	@Test
	@DisplayName("과부하 인원이 제한(null)으로 오면 detailRestricted를 true로 알린다")
	void marksRestrictedDetail() {
		returnsScore(PROJECT_ID, summary(null));
		returnsDelays(PROJECT_ID, List.of());

		final String result = tool.getProjectRisks(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).contains("\"overloadedCount\":null", "\"detailRestricted\":true");
	}

	@Test
	@DisplayName("프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)는 PROJECT_DATA_NOT_ALLOWED이고 아무것도 조회하지 않는다")
	void deniesSystemAdmin() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);

		final String result = tool.getProjectRisks(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		verifyNoInteractions(riskScoreQueryService, riskDetectionQueryService);
	}

	@Test
	@DisplayName("권한 확인이 실패하면 RISK_UNAVAILABLE이고 아무것도 조회하지 않는다")
	void reportsGuardFailure() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));

		final String result = tool.getProjectRisks(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"RISK_UNAVAILABLE\"}");
		verifyNoInteractions(riskScoreQueryService, riskDetectionQueryService);
	}

	@Test
	@DisplayName("질문자 정보가 없으면 UNAUTHORIZED를 돌려주고 아무것도 조회하지 않는다")
	void requiresUser() {
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		assertThat(tool.getProjectRisks(PROJECT_ID, noUser)).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(riskScoreQueryService, riskDetectionQueryService, projectDataGuard);
	}

	@Test
	@DisplayName("프로젝트 ID가 없거나 0이면 화면의 프로젝트를 쓰고, 화면에도 없으면 PROJECT_REQUIRED를 돌려준다")
	void usesScreenProject() {
		returnsScore(9L, summary(0L));
		returnsDelays(9L, List.of());

		tool.getProjectRisks(0L, contextOnProject(new ToolCallCollector(), 9L));

		verify(riskScoreQueryService).find(USER_ID, 9L, null, false);
		assertThat(tool.getProjectRisks(null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
	}

	@Test
	@DisplayName("볼 수 없거나 없는 프로젝트는 PROJECT_NOT_FOUND, 그 밖의 조회 실패는 RISK_UNAVAILABLE이며 서비스 원문 메시지는 보내지 않는다")
	void mapsServiceErrors() {
		when(riskScoreQueryService.find(eq(USER_ID), eq(8L), isNull(), eq(false)))
			.thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		when(riskScoreQueryService.find(eq(USER_ID), eq(9L), isNull(), eq(false)))
			.thenThrow(new CustomException(ErrorCode.RISK_SNAPSHOT_NOT_FOUND));

		assertThat(tool.getProjectRisks(8L, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_NOT_FOUND\"}");
		assertThat(tool.getProjectRisks(9L, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"RISK_UNAVAILABLE\"}");
	}

	@Test
	@DisplayName("지연 감지 조회가 실패해도 오류 코드만 돌려주고 출처는 남기지 않는다")
	void mapsDetectionError() {
		returnsScore(PROJECT_ID, summary(0L));
		when(riskDetectionQueryService.findDelays(USER_ID, PROJECT_ID))
			.thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getProjectRisks(PROJECT_ID, context(collector));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_NOT_FOUND\"}");
		assertThat(collector.sources()).isEmpty();
	}

	private void returnsScore(final Long projectId, final RiskDashboardSummary summary) {
		when(riskScoreQueryService.find(eq(USER_ID), eq(projectId), isNull(), eq(false)))
			.thenReturn(new RiskScoreResponse(projectId, 100L, summary.baseDate(), summary.calculatedAt(), "v1",
				summary.riskScore(), null, summary, null));
	}

	private void returnsDelays(final Long projectId, final List<RiskDetectionListResponse.Item> items) {
		when(riskDetectionQueryService.findDelays(anyLong(), eq(projectId)))
			.thenReturn(new RiskDetectionListResponse(LocalDate.parse("2026-12-16"), items));
	}

	private static RiskDashboardSummary summary(final Long overloadedCount) {
		return new RiskDashboardSummary(100L, LocalDate.parse("2026-12-16"), CALCULATED_AT, "v1",
			72, 30, 4L, 3L, 2L, 15L, 6L, overloadedCount, 1L, 2L, 5L,
			LocalDate.parse("2026-12-31"), LocalDate.parse("2027-01-06"), 6);
	}

	private static RiskDetectionListResponse.Item delay(
		final long id,
		final String reasonCode,
		final String targetType,
		final long targetId,
		final String targetName,
		final Integer impactDays
	) {
		return new RiskDetectionListResponse.Item(id, reasonCode, targetType, targetId, targetName,
			BigDecimal.ONE, impactDays);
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
