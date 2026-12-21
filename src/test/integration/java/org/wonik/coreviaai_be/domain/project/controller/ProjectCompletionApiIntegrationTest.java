package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** SCRUM-133: PM의 프로젝트 완료·다시 진행. 남은 말단 업무 가드, version 충돌, 권한, 재전송 멱등. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectCompletionApiIntegrationTest extends ProjectApiTestSupport {

	private long projectId;
	private Cookie pmCookie;
	private Cookie developerCookie;

	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private JdbcTemplate jdbc;

	@BeforeEach
	void prepareProject() throws Exception {
		projectId = createProject(validCreateBody("COMPLETE-1"));
		pmCookie = loginAs(creator);
		developerCookie = loginAs(developer);
	}

	@Test
	void pm_completes_project_without_tasks_and_reopens_it() throws Exception {
		final long version = currentVersion();

		final JsonNode completed = readResponse(postJson(path("complete"), pmCookie, body("version", version))
			.andExpect(status().isOk()));
		assertThat(text(completed.get("status"))).isEqualTo("COMPLETED");
		assertThat(completed.get("version").asLong()).isEqualTo(version + 1);

		final JsonNode reopened = readResponse(postJson(path("reopen"), pmCookie, body("version", version + 1))
			.andExpect(status().isOk()));
		assertThat(text(reopened.get("status"))).isEqualTo("IN_PROGRESS");
		assertThat(reopened.get("version").asLong()).isEqualTo(version + 2);

		assertThat(auditLogs(AuditAction.PROJECT_COMPLETED)).singleElement()
			.satisfies(log -> assertThat(log.getDetails()).contains("PLANNED").contains("COMPLETED"));
		assertThat(auditLogs(AuditAction.PROJECT_REOPENED)).hasSize(1);
	}

	@Test
	void open_leaf_task_blocks_completion_until_it_is_done() throws Exception {
		createTask("열린 업무");

		expectError(postJson(path("complete"), pmCookie, body("version", currentVersion())),
			ErrorCode.PROJECT_HAS_ACTIVE_TASKS);
		assertThat(statusOf()).isEqualTo(ProjectStatus.PLANNED);
		assertThat(auditLogs(AuditAction.PROJECT_COMPLETED)).isEmpty();

		jdbc.update("update wbs_tasks set status = 'DONE' where project_id = ?", projectId);
		postJson(path("complete"), pmCookie, body("version", currentVersion())).andExpect(status().isOk());
		assertThat(statusOf()).isEqualTo(ProjectStatus.COMPLETED);
	}

	@Test
	void parent_is_judged_by_its_subtasks_not_its_own_status() throws Exception {
		final long parentId = createTask("상위 업무");
		createSubtask(parentId, "하위 업무");
		jdbc.update("update wbs_tasks set status = 'DONE' where id = ?", parentId);

		expectError(postJson(path("complete"), pmCookie, body("version", currentVersion())),
			ErrorCode.PROJECT_HAS_ACTIVE_TASKS);

		jdbc.update("update wbs_tasks set status = 'DONE' where parent_task_id = ?", parentId);
		jdbc.update("update wbs_tasks set status = 'IN_PROGRESS' where id = ?", parentId);
		postJson(path("complete"), pmCookie, body("version", currentVersion())).andExpect(status().isOk());
		assertThat(statusOf()).isEqualTo(ProjectStatus.COMPLETED);
	}

	@Test
	void stale_version_is_rejected_and_nothing_changes() throws Exception {
		final long version = currentVersion();

		expectError(postJson(path("complete"), pmCookie, body("version", version + 1)), ErrorCode.CONCURRENT_MODIFICATION);
		assertThat(statusOf()).isEqualTo(ProjectStatus.PLANNED);

		postJson(path("complete"), pmCookie, body("version", version)).andExpect(status().isOk());
		expectError(postJson(path("reopen"), pmCookie, body("version", version)), ErrorCode.CONCURRENT_MODIFICATION);
		assertThat(statusOf()).isEqualTo(ProjectStatus.COMPLETED);
	}

	@Test
	void resending_to_the_same_state_returns_current_detail_without_changes() throws Exception {
		final long version = currentVersion();
		postJson(path("complete"), pmCookie, body("version", version)).andExpect(status().isOk());

		final JsonNode again = readResponse(postJson(path("complete"), pmCookie, body("version", version))
			.andExpect(status().isOk()));
		assertThat(text(again.get("status"))).isEqualTo("COMPLETED");
		assertThat(again.get("version").asLong()).isEqualTo(version + 1);
		assertThat(auditLogs(AuditAction.PROJECT_COMPLETED)).hasSize(1);

		postJson(path("reopen"), pmCookie, body("version", version + 1)).andExpect(status().isOk());
		final JsonNode reopenedAgain = readResponse(postJson(path("reopen"), pmCookie, body("version", 0))
			.andExpect(status().isOk()));
		assertThat(text(reopenedAgain.get("status"))).isEqualTo("IN_PROGRESS");
		assertThat(auditLogs(AuditAction.PROJECT_REOPENED)).hasSize(1);
	}

	@Test
	void reopen_on_a_project_that_is_not_completed_changes_nothing() throws Exception {
		final long version = currentVersion();

		final JsonNode result = readResponse(postJson(path("reopen"), pmCookie, body("version", version))
			.andExpect(status().isOk()));
		assertThat(text(result.get("status"))).isEqualTo("PLANNED");
		assertThat(result.get("version").asLong()).isEqualTo(version);
		assertThat(auditLogs(AuditAction.PROJECT_REOPENED)).isEmpty();
	}

	@Test
	void member_who_is_not_pm_cannot_complete_or_reopen() throws Exception {
		final long version = currentVersion();

		postJson(path("complete"), developerCookie, body("version", version)).andExpect(status().isForbidden());
		assertThat(statusOf()).isEqualTo(ProjectStatus.PLANNED);

		postJson(path("complete"), pmCookie, body("version", version)).andExpect(status().isOk());
		postJson(path("reopen"), developerCookie, body("version", version + 1)).andExpect(status().isForbidden());
		assertThat(statusOf()).isEqualTo(ProjectStatus.COMPLETED);
	}

	@Test
	void missing_or_negative_version_is_bad_request() throws Exception {
		postJson(path("complete"), pmCookie, new HashMap<>()).andExpect(status().isBadRequest());
		postJson(path("complete"), pmCookie, body("version", -1)).andExpect(status().isBadRequest());
		final Map<String, Object> nullVersion = new HashMap<>();
		nullVersion.put("version", null);
		postJson(path("reopen"), pmCookie, nullVersion).andExpect(status().isBadRequest());
		assertThat(statusOf()).isEqualTo(ProjectStatus.PLANNED);
	}

	@Test
	void unknown_project_is_not_found() throws Exception {
		postJson(PROJECTS + "/" + (projectId + 1000) + "/complete", pmCookie, body("version", 0))
			.andExpect(status().isNotFound());
	}

	private String path(final String action) {
		return PROJECTS + "/" + projectId + "/" + action;
	}

	private long currentVersion() {
		return projectRepository.findById(projectId).orElseThrow().getVersion();
	}

	private ProjectStatus statusOf() {
		return projectRepository.findById(projectId).orElseThrow().getStatus();
	}

	private long createTask(final String name) throws Exception {
		return readResponse(postJson(PROJECTS + "/" + projectId + "/wbs/tasks", pmCookie,
			body("requestId", UUID.randomUUID().toString(), "name", name,
				"startDate", "2026-12-01", "endDate", "2026-12-10"))).get("taskId").asLong();
	}

	private void createSubtask(final long parentId, final String name) throws Exception {
		readResponse(postJson(PROJECTS + "/" + projectId + "/wbs/tasks", pmCookie,
			body("requestId", UUID.randomUUID().toString(), "parentTaskId", parentId, "name", name,
				"startDate", "2026-12-01", "endDate", "2026-12-10")));
	}
}
