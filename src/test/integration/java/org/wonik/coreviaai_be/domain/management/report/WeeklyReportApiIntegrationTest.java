package org.wonik.coreviaai_be.domain.management.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * 주간 리포트 초안(FR-RPT-01). AI 연결이 없어도 수치는 돌려주고, PM이 아니면 만들지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WeeklyReportApiIntegrationTest extends ProjectApiTestSupport {

	@Autowired
	private WbsTaskRepository taskRepository;

	@Test
	void pmReceivesServerFactsWhenAiIsNotConfigured() throws Exception {
		final long projectId = createProject(validCreateBody("WEEK01"));
		taskRepository.save(WbsTask.task(projectId, 0, new TaskDetails(
			"금주 진행", null, java.util.Set.of(), LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-05"), null
		), WbsItemSource.MANUAL, creator.getId()));
		final Cookie pm = loginAs(creator);

		final JsonNode body = readResponse(postJson(
			PROJECTS + "/" + projectId + "/weekly-report-drafts",
			pm,
			body("startDate", "2026-12-01", "endDate", "2026-12-07")));

		assertThat(body.get("progress").asInt()).isZero();
		assertThat(body.get("inProgressThisWeek")).hasSize(1);
		assertThat(body.get("inProgressThisWeek").get(0).get("name").asString()).isEqualTo("금주 진행");
		assertThat(body.get("draftText").isNull()).isTrue();
		assertThat(body.get("requests")).isNotEmpty();
		assertThat(body.get("worklogCount").asInt()).isZero();

		expectError(postJson(
			PROJECTS + "/" + projectId + "/weekly-report-drafts",
			loginAs(developer),
			body("startDate", "2026-12-01", "endDate", "2026-12-07")), ErrorCode.PROJECT_PM_ONLY);
		expectError(postJson(
			PROJECTS + "/" + projectId + "/weekly-report-drafts",
			pm,
			body("startDate", "2026-12-31", "endDate", "2026-12-01")), ErrorCode.WEEKLY_REPORT_RANGE_INVALID);
	}

	@Test
	void rangeLongerThanThirtyOneDaysIsRejected() throws Exception {
		final long projectId = createProject(validCreateBody("WEEK02"));
		postJson(
			PROJECTS + "/" + projectId + "/weekly-report-drafts",
			loginAs(creator),
			body("startDate", "2026-12-01", "endDate", "2027-01-01"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value(ErrorCode.WEEKLY_REPORT_RANGE_INVALID.name()));
	}
}
