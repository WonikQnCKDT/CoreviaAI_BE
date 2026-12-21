package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.math.BigDecimal;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.global.common.exception.ErrorCode;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MyOverloadApiIntegrationTest extends ProjectApiTestSupport {
	private static final String URL = "/api/me/risk-overloads";
	@Autowired
	private RiskSnapshotRepository snapshots;
	private long project;
	private Cookie pm;

	@BeforeEach
	void setup() throws Exception {
		clock.setInstant(Instant.parse("2026-12-10T03:00:00Z"));
		project = createProject(validCreateBody("MY-RISK-1"));
		pm = loginAs(creator);
	}

	@Test
	void ownWeeklyLoadMatchesProjectPreviewWithoutPersisting() throws Exception {
		final long other = createProject(validCreateBody("MY-RISK-2"));
		createTask(project,"This week","2026-12-07","2026-12-11",4.0,developer.getId());
		createTask(other,"Next week","2026-12-14","2026-12-18",5.0,developer.getId());
		createTask(project,"Overdue","2026-12-07","2026-12-08",1.0,developer.getId());
		createTask(project,"Someone else","2026-12-10","2026-12-11",20.0,creator.getId());
		final Cookie member = loginAs(developer);
		final var week = readResponse(getAs(member,URL));
		assertThat(week.get("startDate").asString()).isEqualTo("2026-12-07");
		assertThat(week.get("endDate").asString()).isEqualTo("2026-12-13");
		assertThat(week.get("effectiveStartDate").asString()).isEqualTo("2026-12-10");
		assertThat(week.get("workdays").asInt()).isEqualTo(2);
		assertThat(week.get("requiredMd").decimalValue()).isEqualByComparingTo("5");
		assertThat(week.get("availableMd").decimalValue()).isEqualByComparingTo("2");
		assertThat(week.get("excessMd").decimalValue()).isEqualByComparingTo("3");
		assertThat(week.get("judgment").asString()).isEqualTo("OVERLOAD_RISK");
		assertThat(week.get("tasks")).hasSize(2);
		assertThat(week.get("tasks").valueStream().map(row -> row.get("requiredMd").decimalValue())
			.reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo("5");

		var next = readResponse(getAs(member,URL+"?startDate=2026-12-14&endDate=2026-12-20"));
		assertThat(next.get("requiredMd").decimalValue()).isEqualByComparingTo("5");
		assertThat(next.get("availableMd").decimalValue()).isEqualByComparingTo("5");
		assertThat(next.get("judgment").asString()).isEqualTo("NORMAL");
		var selected = readResponse(getAs(member,URL+"?startDate=2026-12-10&endDate=2026-12-16"));
		var preview = readResponse(getAs(pm,PROJECTS+"/{id}/risk-overloads/preview?startDate=2026-12-10&endDate=2026-12-16",project));
		var row = preview.get("assignees").valueStream().filter(a -> a.get("userId").asLong()==developer.getId()).findFirst().orElseThrow();
		assertThat(selected.get("requiredMd").decimalValue()).isEqualByComparingTo(row.get("requiredMd").decimalValue());
		assertThat(selected.get("loadPct").decimalValue()).isEqualByComparingTo(row.get("loadPct").decimalValue());
		assertThat(snapshots.count()).isZero();
	}

	@Test
	void emptyAndPastAreNotNormalAndCallerCannotSelectAnotherUser() throws Exception {
		createTask(project,"Other user's work","2026-12-10","2026-12-11",8.0,developer.getId());
		var empty = readResponse(getAs(loginAs(outsider), URL+"?userId="+developer.getId()));
		assertThat(empty.get("status").asString()).isEqualTo("NO_INPUT");
		assertThat(empty.get("judgment").isNull()).isTrue();
		var past = readResponse(getAs(loginAs(developer),URL+"?startDate=2026-11-30&endDate=2026-12-06"));
		assertThat(past.get("status").asString()).isEqualTo("NO_REMAINING_WORKDAYS");
		assertThat(past.get("requiredMd").isNull()).isTrue();
		expectError(getAs(loginAs(developer),URL+"?startDate=2026-12-10"),ErrorCode.INVALID_RISK_ANALYSIS_PERIOD);
		expectError(getAs(loginAs(developer),URL+"?startDate=2026-12-20&endDate=2026-12-10"),ErrorCode.INVALID_RISK_ANALYSIS_PERIOD);
		getAs(null,URL).andExpect(status().isUnauthorized());
	}

	private void createTask(final long id, final String name, final String start, final String end,
		final double effort, final Long assignee) throws Exception {
		readResponse(postJson(PROJECTS+"/"+id+"/wbs/tasks",pm,
			body("requestId",newRequestId(),"parentTaskId",null,"name",name,"assigneeUserId",assignee,
				"startDate",start,"endDate",end,"estimatedHours", effort * 8)));
	}
}
