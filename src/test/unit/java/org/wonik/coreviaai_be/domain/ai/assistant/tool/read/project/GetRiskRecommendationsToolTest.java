package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.data.domain.Pageable;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Candidate;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.EvaluationStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskDetectionQueryService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class GetRiskRecommendationsToolTest {

	private static final Long USER_ID = 4L;
	private static final Long PROJECT_ID = 7L;
	private static final Long SNAPSHOT_ID = 100L;
	/** 담당자 ID. 모델에 보내면 안 되는 값이라 다른 숫자와 겹치지 않게 크게 잡는다. */
	private static final long PERSON_ID = 98765L;
	/** 2026-12-17(목) 12:00 한국 시간. */
	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");
	/** 한국 시간으로 2026-12-17 00:30. UTC 날짜(12/16)와 달라 한국 날짜로 바뀌는지 확인할 수 있다. */
	private static final Instant CALCULATED_AT = Instant.parse("2026-12-16T15:30:00Z");

	private final RiskMitigationRecommendationService recommendationService = mock(RiskMitigationRecommendationService.class);
	private final RiskDetectionQueryService riskDetectionQueryService = mock(RiskDetectionQueryService.class);
	private final RiskSnapshotRepository snapshotRepository = mock(RiskSnapshotRepository.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final GetRiskRecommendationsTool tool =
		new GetRiskRecommendationsTool(recommendationService, riskDetectionQueryService, snapshotRepository,
			projectDataGuard, Clock.fixed(NOW, ZoneOffset.UTC), new AssistantTextMasker(""));

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자. 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	@Test
	@DisplayName("서버가 계산한 대응 방안과 점수·날짜를 보내고, 대상 업무를 출처로 남기며, 담당자 ID는 보내지 않는다")
	void sendsRecommendationsAndSources() {
		returnsDelays(List.of(delay(1L, "OVERDUE", "TASK", 11L, "권한 체계 설계", 6)));
		returnsLatestSnapshot();
		returnsView(List.of(ranked(1, "지원 인력 투입 2 MD", ChangeType.SUPPORT, 11L, null)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(collector));

		verify(recommendationService).recommend(USER_ID, PROJECT_ID, SNAPSHOT_ID);
		assertThat(result)
			.contains("\"projectId\":7", "\"today\":\"2026-12-17\"", "\"total\":1")
			.contains("\"baseDate\":\"2026-12-16\"", "\"calculatedDate\":\"2026-12-17\"", "\"riskScore\":72",
				"\"projectExpectedEnd\":\"2027-01-06\"", "\"projectDelayDays\":6", "\"evaluatedCount\":12")
			.contains("{\"priority\":1,\"title\":\"지원 인력 투입 2 MD\",\"kind\":\"SUPPORT\",\"targetName\":\"권한 체계 설계\","
				+ "\"scoreBefore\":72,\"scoreAfter\":60,\"scoreReduction\":12,"
				+ "\"expectedEndBefore\":\"2027-01-06\",\"expectedEndAfter\":\"2026-12-31\","
				+ "\"delayDaysBefore\":6,\"delayDaysAfter\":0}")
			.doesNotContain(String.valueOf(PERSON_ID));
		assertThat(collector.sources())
			.containsExactly(new AgentSource(AgentSourceType.TASK, 11L, "권한 체계 설계", null, null));
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("순위가 높은 순서로 5건까지만 보내고, 같은 업무는 출처를 한 번만 남긴다")
	void sortsAndCaps() {
		returnsDelays(List.of(delay(1L, "OVERDUE", "TASK", 11L, "권한 체계 설계", 6)));
		returnsLatestSnapshot();
		final List<RankedResponse> many = new ArrayList<>();
		for (final int priority : new int[] {4, 6, 2, 1, 5, 3}) {
			many.add(ranked(priority, "방안 " + priority, ChangeType.ASSIGNEES, 11L, null));
		}
		returnsView(many);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(collector));

		assertThat(result).contains("\"total\":6");
		assertThat(result.indexOf("방안 1")).isLessThan(result.indexOf("방안 2"));
		assertThat(result.indexOf("방안 2")).isLessThan(result.indexOf("방안 5"));
		assertThat(result).doesNotContain("방안 6");
		assertThat(collector.sources()).hasSize(1);
	}

	@Test
	@DisplayName("모델에 보내는 대상 업무 이름에서 공정·고객 정보를 가리고, 출처 제목은 그대로 둔다")
	void masksTargetName() {
		returnsDelays(List.of(delay(1L, "OVERDUE", "TASK", 11L, "공정명: 가상공정", 6)));
		returnsLatestSnapshot();
		returnsView(List.of(ranked(1, "업무 담당자 재배정", ChangeType.ASSIGNEES, 11L, null)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(collector));

		assertThat(result).contains("공정명: ****").doesNotContain("가상공정");
		assertThat(collector.sources())
			.containsExactly(new AgentSource(AgentSourceType.TASK, 11L, "공정명: 가상공정", null, null));
	}

	@Test
	@DisplayName("대상 업무 이름이 긴 경우 40자까지만 보낸다")
	void shortensLongName() {
		returnsDelays(List.of(delay(1L, "OVERDUE", "TASK", 11L, "가".repeat(60), 6)));
		returnsLatestSnapshot();
		returnsView(List.of(ranked(1, "업무 담당자 재배정", ChangeType.ASSIGNEES, 11L, null)));

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).contains("\"targetName\":\"" + "가".repeat(GetRiskRecommendationsTool.NAME_LENGTH) + "\"")
			.doesNotContain("가".repeat(GetRiskRecommendationsTool.NAME_LENGTH + 1));
	}

	@Test
	@DisplayName("지연 목록에 없는 업무는 이름을 비우고 출처 제목을 '업무'로 하며, 새로 만드는 업무(음수 ID)는 출처로 남기지 않는다")
	void handlesUnknownAndNewTasks() {
		returnsDelays(List.of());
		returnsLatestSnapshot();
		returnsView(List.of(
			ranked(1, "지원 인력 투입 1 MD", ChangeType.SUPPORT, 12L, null),
			ranked(2, "업무 추가", ChangeType.ADD_TASK, -1L, "보완 작업")));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(collector));

		assertThat(result).contains("\"kind\":\"SUPPORT\",\"targetName\":\"\"", "\"kind\":\"ADD_TASK\",\"targetName\":\"보완 작업\"");
		assertThat(collector.sources())
			.containsExactly(new AgentSource(AgentSourceType.TASK, 12L, "업무", null, null));
	}

	@Test
	@DisplayName("효과가 확인된 방안이 없으면 total 0과 빈 목록을 보내고, 출처는 남기지 않는다")
	void sendsEmptyRecommendations() {
		returnsDelays(List.of());
		returnsLatestSnapshot();
		returnsView(List.of());
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(collector));

		assertThat(result).contains("\"recommendations\":[]", "\"total\":0");
		assertThat(collector.sources()).isEmpty();
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("수동 분석이 한 번도 없으면 NO_MANUAL_ANALYSIS를 돌려주고 대응 방안은 계산하지 않는다")
	void reportsNoManualAnalysis() {
		returnsDelays(List.of());
		when(snapshotRepository.findManualAnalysisHistory(eq(PROJECT_ID), any(Pageable.class))).thenReturn(List.of());

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"NO_MANUAL_ANALYSIS\"}");
		verify(recommendationService, never()).recommend(anyLong(), anyLong(), anyLong());
	}

	@Test
	@DisplayName("프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)는 PROJECT_DATA_NOT_ALLOWED이고 아무것도 조회하지 않는다")
	void deniesSystemAdmin() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		verifyNoInteractions(recommendationService, riskDetectionQueryService, snapshotRepository);
	}

	@Test
	@DisplayName("권한 확인이 실패하면 RISK_UNAVAILABLE이고 아무것도 조회하지 않는다")
	void reportsGuardFailure() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"RISK_UNAVAILABLE\"}");
		verifyNoInteractions(recommendationService, riskDetectionQueryService, snapshotRepository);
	}

	@Test
	@DisplayName("질문자 정보가 없으면 UNAUTHORIZED를 돌려주고 아무것도 조회하지 않는다")
	void requiresUser() {
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		assertThat(tool.getRiskRecommendations(PROJECT_ID, noUser)).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(recommendationService, riskDetectionQueryService, snapshotRepository, projectDataGuard);
	}

	@Test
	@DisplayName("프로젝트 ID가 없거나 0이면 화면의 프로젝트를 쓰고, 화면에도 없으면 PROJECT_REQUIRED를 돌려준다")
	void usesScreenProject() {
		when(riskDetectionQueryService.findDelays(anyLong(), eq(9L)))
			.thenReturn(new RiskDetectionListResponse(LocalDate.parse("2026-12-16"), List.of()));
		when(snapshotRepository.findManualAnalysisHistory(eq(9L), any(Pageable.class))).thenReturn(List.of());

		tool.getRiskRecommendations(0L, contextOnProject(new ToolCallCollector(), 9L));

		verify(snapshotRepository).findManualAnalysisHistory(eq(9L), any(Pageable.class));
		assertThat(tool.getRiskRecommendations(null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
	}

	@Test
	@DisplayName("열람 권한 확인(지연 목록 조회)이 실패하면 오류 코드만 돌려주고 수동 분석 이력은 조회하지 않는다")
	void checksAccessBeforeHistory() {
		when(riskDetectionQueryService.findDelays(USER_ID, 8L)).thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		when(riskDetectionQueryService.findDelays(USER_ID, 9L)).thenThrow(new CustomException(ErrorCode.FEATURE_DISABLED));

		assertThat(tool.getRiskRecommendations(8L, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_NOT_FOUND\"}");
		assertThat(tool.getRiskRecommendations(9L, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"RISK_UNAVAILABLE\"}");
		verifyNoInteractions(snapshotRepository, recommendationService);
	}

	@Test
	@DisplayName("대응 방안 계산이 실패하면 오류 코드만 돌려주고 서비스 원문 메시지와 출처는 보내지 않는다")
	void mapsRecommendationError() {
		returnsDelays(List.of(delay(1L, "OVERDUE", "TASK", 11L, "권한 체계 설계", 6)));
		returnsLatestSnapshot();
		when(recommendationService.recommend(USER_ID, PROJECT_ID, SNAPSHOT_ID))
			.thenThrow(new CustomException(ErrorCode.RISK_SNAPSHOT_NOT_FOUND));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.getRiskRecommendations(PROJECT_ID, context(collector));

		assertThat(result).isEqualTo("{\"error\":\"RISK_UNAVAILABLE\"}");
		assertThat(collector.sources()).isEmpty();
	}

	private void returnsDelays(final List<RiskDetectionListResponse.Item> items) {
		when(riskDetectionQueryService.findDelays(anyLong(), eq(PROJECT_ID)))
			.thenReturn(new RiskDetectionListResponse(LocalDate.parse("2026-12-16"), items));
	}

	private void returnsLatestSnapshot() {
		final RiskSnapshot snapshot = mock(RiskSnapshot.class);
		when(snapshot.getId()).thenReturn(SNAPSHOT_ID);
		when(snapshot.getCalculatedAt()).thenReturn(CALCULATED_AT);
		when(snapshotRepository.findManualAnalysisHistory(eq(PROJECT_ID), any(Pageable.class))).thenReturn(List.of(snapshot));
	}

	private void returnsView(final List<RankedResponse> recommendations) {
		when(recommendationService.recommend(USER_ID, PROJECT_ID, SNAPSHOT_ID))
			.thenReturn(new RecommendationView(SNAPSHOT_ID, PROJECT_ID, LocalDate.parse("2026-12-16"),
				LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), "V1", "v1",
				72, new BigDecimal("72.4"), LocalDate.parse("2027-01-06"), 6, true, 12, false, recommendations));
	}

	private static RankedResponse ranked(
		final int priority,
		final String title,
		final ChangeType type,
		final long taskId,
		final String taskName
	) {
		final Change change = new Change(type, taskId, Set.of(PERSON_ID), BigDecimal.valueOf(2),
			LocalDate.parse("2026-12-18"), null, null, null, taskName);
		final Candidate candidate = new Candidate("C-" + priority, title, List.of(change));
		return new RankedResponse(priority, new Assessment(candidate, EvaluationStatus.IMPROVED, ImpactStatus.PROJECT_END,
			new BigDecimal("72.4"), new BigDecimal("60.1"), new BigDecimal("12.3"), 72, 60, 12,
			LocalDate.parse("2027-01-06"), LocalDate.parse("2026-12-31"), 6, 0));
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

