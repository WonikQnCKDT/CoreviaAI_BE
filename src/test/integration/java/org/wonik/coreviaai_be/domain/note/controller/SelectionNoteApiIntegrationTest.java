package org.wonik.coreviaai_be.domain.note.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** FR-PSN-07 선택 텍스트를 개인 노트와 원본 링크로 저장한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SelectionNoteApiIntegrationTest extends ProjectApiTestSupport {

	@Test
	void savesVisibleTaskTextIntoTheInboxAndHidesInvisibleSources() throws Exception {
		final Map<String, Object> project = validCreateBody("SEL-1");
		project.put("visibility", "MEMBERS_ONLY");
		final long projectId = createProject(project);
		final Cookie pm = loginAs(creator);
		final long taskId = readResponse(postJson("/api/projects/" + projectId + "/wbs/tasks", pm, body(
			"parentTaskId", null, "name", "설계", "description", null, "assigneeUserId", developer.getId(),
			"startDate", "2026-12-01", "endDate", "2026-12-10", "estimatedEffort", null)))
			.get("taskId").asLong();

		final JsonNode saved = created(postJson("/api/me/notes/selections", pm, body(
			"sourceType", "TASK", "sourceId", taskId, "projectId", projectId,
			"selectedText", "  범위에서 제외할 항목  ", "folderId", null)));
		assertThat(saved.get("noteId").asLong()).isPositive();
		assertThat(saved.get("folderId").asLong()).isPositive();
		assertThat(jdbcTemplate.queryForObject(
			"select content from notes where id = ?", String.class, saved.get("noteId").asLong()))
			.contains("범위에서 제외할 항목")
			.contains("/projects/" + projectId + "/tasks/" + taskId);
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from note_links where note_id = ? and target_type = 'TASK' and target_id = ?",
			Integer.class, saved.get("noteId").asLong(), taskId)).isEqualTo(1);

		expectError(postJson("/api/me/notes/selections", loginAs(salesExecutive), body(
			"sourceType", "TASK", "sourceId", taskId, "projectId", projectId, "selectedText", "숨김")),
			ErrorCode.PROJECT_NOT_FOUND);
		expectError(postJson("/api/me/notes/selections", pm, body(
			"sourceType", "BOARD_POST", "sourceId", 1, "projectId", projectId, "selectedText", "게시글")),
			ErrorCode.FEATURE_DISABLED);
	}

	private JsonNode created(final ResultActions actions) throws Exception {
		final MvcResult result = actions.andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}
}
