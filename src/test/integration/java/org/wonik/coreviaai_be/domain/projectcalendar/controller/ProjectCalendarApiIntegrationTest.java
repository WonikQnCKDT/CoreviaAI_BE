package org.wonik.coreviaai_be.domain.projectcalendar.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectCalendarApiIntegrationTest extends ProjectApiTestSupport {

	private static final String FROM = "2026-12-01T15:00:00Z";
	private static final String TO = "2026-12-04T15:00:00Z";

	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private JdbcTemplate jdbc;

	private long projectId;
	private Cookie pm;

	@BeforeEach
	void prepareProject() throws Exception {
		final Map<String, Object> body = validCreateBody("CAL-1");
		body.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "CALENDAR"));
		projectId = createProject(body);
		pm = loginAs(creator);
	}

	@Test
	void memberCanRegisterAnEventAndSeeItWithTaskSchedules() throws Exception {
		final Cookie developerCookie = loginAs(developer);
		final JsonNode created = readResponse(postJson(events(), developerCookie, event("중간보고", "2026-12-02T01:00:00Z", "2026-12-02T02:00:00Z")));
		assertThat(created.get("source").asString()).isEqualTo("EVENT");
		assertThat(created.get("title").asString()).isEqualTo("중간보고");

		postJson(PROJECTS + "/" + projectId + "/wbs/tasks", pm, body(
			"parentTaskId", null, "name", "설계", "description", null, "assigneeUserId", null,
			"startDate", "2026-12-02", "endDate", "2026-12-03", "estimatedEffort", null))
			.andExpect(status().isOk());
		postJson(PROJECTS + "/" + projectId + "/wbs/tasks", pm, body(
			"parentTaskId", null, "name", "조회 범위 밖", "description", null, "assigneeUserId", null,
			"startDate", "2026-12-01", "endDate", "2026-12-01", "estimatedEffort", null))
			.andExpect(status().isOk());

		final List<String> labels = readResponse(getAs(pm, calendarQuery())).valueStream()
			.map(item -> item.get("source").asString() + ":" + item.get("title").asString())
			.toList();
		assertThat(labels).contains("EVENT:중간보고", "TASK:설계").doesNotContain("TASK:조회 범위 밖");
	}

	@Test
	void outsiderCannotReadOrCreateAndDisabledFeatureKeepsTheRow() throws Exception {
		final Map<String, Object> hidden = validCreateBody("CAL-HIDE");
		hidden.put("visibility", "MEMBERS_ONLY");
		hidden.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "CALENDAR"));
		final long hiddenId = createProject(hidden);
		expectError(getAs(loginAs(outsider), calendarQuery(hiddenId)), ErrorCode.PROJECT_NOT_FOUND);
		expectError(postJson(events(hiddenId), loginAs(outsider), event("외부", "2026-12-02T01:00:00Z", "2026-12-02T02:00:00Z")),
			ErrorCode.PROJECT_NOT_FOUND);

		readResponse(postJson(events(), pm, event("최종보고", "2026-12-03T01:00:00Z", "2026-12-03T02:00:00Z")));
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		patchJson(pm, body("version", version, "features", List.of("WBS", "KANBAN", "DELIVERABLE")),
			PROJECTS + "/{id}/settings", projectId).andExpect(status().isOk());

		expectError(getAs(pm, calendarQuery()), ErrorCode.FEATURE_DISABLED);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_calendar_events WHERE project_id = ?", Long.class, projectId))
			.isEqualTo(1L);

		final long restoredVersion = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		patchJson(pm, body("version", restoredVersion, "features", List.of("WBS", "KANBAN", "DELIVERABLE", "CALENDAR")),
			PROJECTS + "/{id}/settings", projectId).andExpect(status().isOk());
		assertThat(readResponse(getAs(pm, calendarQuery())).valueStream().map(item -> item.get("title").asString()).toList())
			.contains("최종보고");
	}

	@Test
	void archivedProjectRejectsRegistrationAndInvalidPeriodIsRejected() throws Exception {
		final var project = projectRepository.findById(projectId).orElseThrow();
		project.archive(Instant.parse("2026-01-01T00:00:00Z"));
		projectRepository.saveAndFlush(project);
		expectError(postJson(events(), pm, event("보관 중", "2026-12-02T01:00:00Z", "2026-12-02T02:00:00Z")),
			ErrorCode.PROJECT_ARCHIVED_READ_ONLY);

		final Map<String, Object> active = validCreateBody("CAL-PERIOD");
		active.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "CALENDAR"));
		final long activeId = createProject(active);
		expectError(postJson(events(activeId), pm, event("잘못된 기간", "2026-12-02T02:00:00Z", "2026-12-02T01:00:00Z")),
			ErrorCode.INVALID_SCHEDULE_PERIOD);
	}

	private String events() {
		return events(projectId);
	}

	private static String events(final long id) {
		return PROJECTS + "/" + id + "/calendar/events";
	}

	private String calendarQuery() {
		return calendarQuery(projectId);
	}

	private static String calendarQuery(final long id) {
		return PROJECTS + "/" + id + "/calendar?from=" + FROM + "&to=" + TO;
	}

	private static Map<String, Object> event(final String title, final String startAt, final String endAt) {
		return body("title", title, "startAt", startAt, "endAt", endAt, "allDay", false);
	}
}
