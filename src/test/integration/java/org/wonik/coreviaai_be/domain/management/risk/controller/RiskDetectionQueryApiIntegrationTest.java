package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskAnalysisRun;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskDetection;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskReasonCode;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskTargetType;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskAnalysisRunRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskDetectionRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneRepository;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.support.ApiIntegrationTestSupport;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskDetectionQueryApiIntegrationTest extends ApiIntegrationTestSupport {
	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private ProjectMemberRepository memberRepository;
	@Autowired
	private RiskAnalysisRunRepository runRepository;
	@Autowired
	private RiskDetectionRepository detectionRepository;
	@Autowired
	private MilestoneRepository milestoneRepository;

	private Long projectId;
	private User pm;
	private User reader;
	private User outsider;
	private Long milestoneId;

	@BeforeEach
	void arrange() {
		final var department = saveDepartment("Risk Dashboard", null);
		pm = saveUser("risk-dash-pm", USER_PASSWORD, SystemRole.USER, department.getId());
		reader = saveUser("risk-dash-reader", USER_PASSWORD, SystemRole.USER, department.getId());
		outsider = saveUser("risk-dash-outsider", USER_PASSWORD, SystemRole.USER, department.getId());
		final Project project = projectRepository.save(Project.create(
			"RDSH01", "리스크 조회", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31),
			ProjectVisibility.MEMBERS_ONLY, 2L, Methodology.WATERFALL, DepartmentType.SW, pm.getId()));
		projectId = project.getId();
		memberRepository.save(ProjectMember.of(projectId, pm.getId(), ProjectActor.PM));
		memberRepository.save(ProjectMember.of(projectId, reader.getId(), ProjectActor.DEVELOPER));
		final Milestone milestone = milestoneRepository.save(Milestone.of(
			projectId, "통합 검증", LocalDate.of(2026, 12, 20), WbsItemSource.MANUAL, pm.getId()));
		milestoneId = milestone.getId();
		final RiskAnalysisRun run = RiskAnalysisRun.start(LocalDate.of(2026, 12, 15), Instant.parse("2026-12-15T00:00:00Z"), "{}");
		run.succeed(Instant.parse("2026-12-15T00:01:00Z"));
		final RiskAnalysisRun savedRun = runRepository.save(run);
		detectionRepository.save(RiskDetection.delay(savedRun.getId(), projectId,
			RiskReasonCode.MILESTONE_AT_RISK, RiskTargetType.MILESTONE, milestoneId, null, "{}"));
	}

	@Test
	@DisplayName("프로젝트 멤버에게 최근 성공 실행의 지연 감지와 대상 이름을 반환한다")
	void returnsLatestVisibleDelayDetections() throws Exception {
		final Cookie cookie = loginOk(reader.getLoginId(), USER_PASSWORD);
		final JsonNode response = readResponse(getAs(cookie, "/api/projects/{projectId}/risk-detections?type=DELAY", projectId));
		assertThat(response.get("runDate").asString()).isEqualTo("2026-12-15");
		assertThat(response.get("items").size()).isEqualTo(1);
		assertThat(response.get("items").get(0).get("targetId").asLong()).isEqualTo(milestoneId);
		assertThat(response.get("items").get(0).get("targetName").asString()).isEqualTo("통합 검증");
		assertThat(response.get("items").get(0).get("impactDays").isNull()).isTrue();
	}

	@Test
	@DisplayName("볼 수 없는 프로젝트의 리스크 결과는 숨긴다")
	void hidesDetectionsForInvisibleProject() throws Exception {
		final Cookie cookie = loginOk(outsider.getLoginId(), USER_PASSWORD);
		expectError(getAs(cookie, "/api/projects/{projectId}/risk-detections?type=DELAY", projectId), ErrorCode.PROJECT_NOT_FOUND);
	}
}
