package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.global.common.exception.ErrorCode;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OverloadPeriodApiIntegrationTest extends ProjectApiTestSupport {

	private static final String PREVIEW = PROJECTS + "/{projectId}/risk-overloads/preview";
	private static final Instant NOW = Instant.parse("2026-12-10T03:00:00Z");
	private static final LocalDate BASE = LocalDate.of(2026, 12, 9);

	@Autowired
	private RiskSnapshotRepository snapshots;
	@Autowired
	private ProjectRiskLatestRepository latest;

	private long projectId;
	private Cookie pm;

	@BeforeEach
	void setup() throws Exception {
		clock.setInstant(NOW);
		projectId = createProject(validCreateBody("RISK-WINDOW-1"));
		pm = loginAs(creator);
	}

	@Test
	void sumsCurrentCrossProjectDemandAndLeavesOfficialSnapshotUntouched() throws Exception {
		long other = createProject(validCreateBody("RISK-WINDOW-2"));
		createTask(projectId, "진행 업무", "2026-12-07", "2026-12-11", 4.0);
		createTask(other, "타 프로젝트 업무", "2026-12-14", "2026-12-18", 5.0);
		createTask(projectId, "마감 경과 업무", "2026-12-07", "2026-12-08", 1.0);

		long id = snapshots.saveAndFlush(new RiskSnapshot(projectId, BASE, NOW.minusSeconds(10), "PDF01-2",
			BASE.plusDays(9), BASE.plusDays(9), 0, 3)).getId();
		latest.saveAndFlush(new ProjectRiskLatest(projectId, id, NOW.minusSeconds(10)));

		var first = preview(pm, "2026-12-10", "2026-12-16");
		assertThat(first.get("status").asString()).isEqualTo("READY");
		assertThat(first.get("baseDate").asString()).isEqualTo("2026-12-09");
		assertThat(first.get("workdays").asInt()).isEqualTo(5);
		assertThat(first.get("assigneeCount").asInt()).isEqualTo(1);
		assertThat(first.get("overloadedCount").asInt()).isEqualTo(1);
		var person = first.get("assignees").get(0);
		assertThat(person.get("userId").asLong()).isEqualTo(developer.getId());
		assertThat(person.get("requiredMd").decimalValue()).isEqualByComparingTo("8");
		assertThat(person.get("availableMd").decimalValue()).isEqualByComparingTo("5");
		assertThat(person.get("excessMd").decimalValue()).isEqualByComparingTo("3");
		assertThat(person.get("loadPct").decimalValue()).isEqualByComparingTo("160");
		assertThat(person.get("judgment").asString()).isEqualTo("OVERLOAD_RISK");

		var later = preview(pm, "2026-12-17", "2026-12-18");
		assertThat(later.get("overloadedCount").asInt()).isZero();
		assertThat(later.get("assignees").get(0).get("requiredMd").decimalValue()).isEqualByComparingTo("2");
		assertThat(later.get("assignees").get(0).get("judgment").asString()).isEqualTo("NORMAL");
		assertThat(snapshots.count()).isEqualTo(1);
		assertThat(latest.findById(projectId).orElseThrow().getSnapshotId()).isEqualTo(id);
	}

	@Test
	void distinguishesEmptyInputFromPastPeriodAndRejectsInvalidRange() throws Exception {
		var emptyInput = preview(pm, "2026-12-10", "2026-12-16");
		assertThat(emptyInput.get("status").asString()).isEqualTo("NO_INPUT");
		assertThat(emptyInput.get("overloadedCount").isNull()).isTrue();
		var past = preview(pm, "2026-12-01", "2026-12-08");
		assertThat(past.get("status").asString()).isEqualTo("NO_REMAINING_WORKDAYS");
		assertThat(past.get("workdays").asInt()).isZero();
		assertThat(past.get("assignees")).isEmpty();
		assertThat(past.get("overloadedCount").isNull()).isTrue();
		expectError(getAs(pm, PREVIEW + "?startDate=2026-12-18&endDate=2026-12-10", projectId),
			ErrorCode.INVALID_RISK_ANALYSIS_PERIOD);
		expectError(getAs(pm, PREVIEW + "?startDate=2026-12-10&endDate=2027-04-10", projectId),
			ErrorCode.INVALID_RISK_ANALYSIS_PERIOD);
		getAs(pm, PREVIEW + "?startDate=2026-12-10", projectId).andExpect(status().isBadRequest());
	}

	@Test
	void appliesExistingOverloadVisibility() throws Exception {

		createTask(
				projectId,
				"공수 초과",
				"2026-12-10",
				"2026-12-11",
				8.0);

		// 기존 경영진의 부서별 집계 제한 유지
		var executive =
				preview(
						loginAs(itExecutive),
						"2026-12-10",
						"2026-12-11");

		assertThat(executive.get("scope").asString())
				.isEqualTo("DEPARTMENTS");

		assertThat(executive.get("assignees"))
				.isEmpty();

		assertThat(executive.get("assigneeCount").isNull())
				.isTrue();

		assertThat(executive.get("overloadedCount").asInt())
				.isEqualTo(1);

		assertThat(executive.get("departments")
				.get(0)
				.get("departmentId").asLong())
				.isEqualTo(devTeam.getId());

		// 일반 구성원의 상세 과부하 조회 허용
		var member =
				preview(
						loginAs(developer),
						"2026-12-10",
						"2026-12-11");

		assertThat(member.get("scope").asString())
				.isEqualTo("ASSIGNEES");

		assertThat(member.get("overloadedCount").asInt())
				.isEqualTo(1);

		assertThat(member.get("assignees"))
				.isNotEmpty();

		var pmView =
				preview(
						pm,
						"2026-12-10",
						"2026-12-11");

		assertThat(member.get("assignees"))
				.isEqualTo(pmView.get("assignees"));
	}

	private void createTask(final long project, final String name, final String start, final String end,
		final double effort) throws Exception {
		readResponse(postJson(PROJECTS + "/" + project + "/wbs/tasks", pm,
			body("requestId", newRequestId(), "parentTaskId", null, "name", name, "assigneeUserId",
				developer.getId(), "startDate", start, "endDate", end, "estimatedHours", effort * 8)));
	}

	private JsonNode preview(final Cookie cookie, final String start, final String end) throws Exception {
		return readResponse(getAs(cookie, PREVIEW + "?startDate={start}&endDate={end}", projectId, start, end));
	}
}
