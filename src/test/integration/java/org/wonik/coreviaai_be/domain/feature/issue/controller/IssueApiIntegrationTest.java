package org.wonik.coreviaai_be.domain.feature.issue.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** FR-ISS-01·02 이슈 등록과 워크플로. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IssueApiIntegrationTest extends ProjectApiTestSupport {

	private long projectId;
	private long phaseId;
	private long taskId;
	private User qa;
	private Cookie developerCookie;
	private Cookie qaCookie;
	private Cookie pm;

	@BeforeEach
	void createProject() throws Exception {
		qa = saveUser("qa-issue", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final Map<String, Object> body = validCreateBody("ISS-2026");
		body.put("actors", List.of("PM", "BUSINESS_OWNER", "DEVELOPER", "QA"));
		body.put("members", List.of(
			member(developer.getId(), "DEVELOPER"),
			member(businessOwner.getId(), "BUSINESS_OWNER"),
			member(qa.getId(), "QA")));
		body.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "ISSUE"));
		projectId = createProject(body);
		pm = loginAs(creator);
		developerCookie = loginAs(developer);
		qaCookie = loginAs(qa);
		phaseId = phasesOf(pm, projectId).get(0).get("id").asLong();
		taskId = readResponse(postJson("/api/projects/" + projectId + "/wbs/tasks", pm, body("requestId", UUID.randomUUID().toString(),
			"parentTaskId", null, "name", "설계", "description", null, "assigneeUserId", developer.getId(),
			"startDate", "2026-12-01", "endDate", "2026-12-10", "estimatedEffort", null, "phaseId", phaseId)))
			.get("taskId").asLong();
	}

	@Test
	void registersDefectWithTaskAndPhaseAndRejectsMissingDefectDetail() throws Exception {
		expectError(postJson(issues(), developerCookie, issueBody("DEFECT", "MAJOR", "로그인 실패", null, null)),
			ErrorCode.ISSUE_DEFECT_DETAIL_REQUIRED);
		postJson(issues(), developerCookie, body("severity", "MAJOR", "title", "유형 없음")).andExpect(status().isBadRequest());

		final JsonNode created = created(postJson(issues(), developerCookie, issueBody(
			"DEFECT", "CRITICAL", "  로그인 실패  ", "재현", "Chrome")));
		assertThat(created.get("status").asString()).isEqualTo("REGISTERED");
		assertThat(created.get("title").asString()).isEqualTo("로그인 실패");
		assertThat(created.get("relatedTaskId").asLong()).isEqualTo(taskId);
		assertThat(created.get("relatedTaskName").asString()).isEqualTo("설계");
		assertThat(created.get("phaseId").asLong()).isEqualTo(phaseId);
		assertThat(created.get("phaseName").asString()).isNotBlank();
		assertThat(created.get("reopenCount").asInt()).isZero();

		expectError(postJson(issues(), loginAs(outsider), issueBody("GENERAL", "MINOR", "외부", null, null)),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		assertThat(readResponse(getAs(loginAs(outsider), issues())).get("items")).hasSize(1);
	}

	@Test
	void defectClosesOnlyByQaAndReopenIsCounted() throws Exception {
		JsonNode issue = created(postJson(issues(), developerCookie, issueBody("DEFECT", "MAJOR", "결제 오류", "절차", "운영")));
		final long issueId = issue.get("id").asLong();
		expectError(transition(qaCookie, issueId, "CLOSED", issue.get("version").asLong(), false),
			ErrorCode.ISSUE_STATUS_INVALID);
		expectError(transition(developerCookie, issueId, "CONFIRMED", issue.get("version").asLong() + 1, false),
			ErrorCode.CONCURRENT_MODIFICATION);

		issue = step(developerCookie, issue, "CONFIRMED");
		issue = step(developerCookie, issue, "RESOLVING");
		issue = step(developerCookie, issue, "VERIFYING");
		expectError(transition(developerCookie, issueId, "CLOSED", issue.get("version").asLong(), false),
			ErrorCode.ISSUE_DEFECT_CLOSE_QA_ONLY);
		expectError(transition(pm, issueId, "CLOSED", issue.get("version").asLong(), true),
			ErrorCode.ISSUE_DEFECT_CLOSE_QA_ONLY);

		final JsonNode closed = readResponse(transition(qaCookie, issueId, "CLOSED", issue.get("version").asLong(), true));
		assertThat(closed.get("status").asString()).isEqualTo("CLOSED");
		assertThat(closed.get("knowledgeNoteId").asLong()).isPositive();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM knowledge_hub_registrations", Integer.class)).isEqualTo(1);

		final JsonNode reopened = readResponse(transition(qaCookie, issueId, "REOPENED", closed.get("version").asLong(), false));
		assertThat(reopened.get("reopenCount").asInt()).isEqualTo(1);
		assertThat(reopened.get("closedAt").isNull()).isTrue();

		patchJson(pm, body("comment", "수정"), issues() + "/" + issueId + "/histories").andExpect(status().isNotFound());
		final JsonNode histories = readResponse(getAs(pm, issues() + "/" + issueId + "/histories"));
		assertThat(histories.get("items")).hasSize(6);
	}

	private JsonNode step(final Cookie cookie, final JsonNode issue, final String status) throws Exception {
		return readResponse(transition(cookie, issue.get("id").asLong(), status, issue.get("version").asLong(), false));
	}

	private ResultActions transition(final Cookie cookie, final long issueId, final String status, final long version,
		final boolean saveToKnowledgeHub) throws Exception {
		return postJson(issues() + "/" + issueId + "/transitions", cookie, body(
			"status", status, "comment", "확인", "version", version, "saveToKnowledgeHub", saveToKnowledgeHub));
	}

	private Map<String, Object> issueBody(final String type, final String severity, final String title,
		final String steps, final String environment) {
		return body("issueType", type, "severity", severity, "title", title, "description", "내용",
			"reproduceSteps", steps, "environment", environment, "assigneeUserId", developer.getId(),
			"dueDate", "2026-12-20", "relatedTaskId", taskId, "phaseId", phaseId);
	}

	private String issues() {
		return "/api/projects/" + projectId + "/issues";
	}

	private JsonNode created(final ResultActions actions) throws Exception {
		final MvcResult result = actions.andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}
}
