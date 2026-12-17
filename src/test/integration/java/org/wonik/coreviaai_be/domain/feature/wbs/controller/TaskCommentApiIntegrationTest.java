package org.wonik.coreviaai_be.domain.feature.wbs.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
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

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** FR-TSK-06 코멘트·멘션·수행 이력. 화면은 이 저장소에 없다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskCommentApiIntegrationTest extends ProjectApiTestSupport {

	private long projectId;
	private long taskId;
	private Cookie pm;
	private Cookie developerCookie;

	@BeforeEach
	void createProjectAndTask() throws Exception {
		projectId = createProject(validCreateBody("CMT-2026"));
		pm = loginAs(creator);
		developerCookie = loginAs(developer);
		taskId = readResponse(postJson("/api/projects/" + projectId + "/wbs/tasks", pm, body("requestId", UUID.randomUUID(),
			"parentTaskId", null,
			"name", "설계",
			"description", null,
			"assigneeUserId", developer.getId(),
			"startDate", "2026-12-01",
			"endDate", "2026-12-10",
			"estimatedEffort", null))).get("taskId").asLong();
	}

	@Test
	void memberCommentNotifiesMentionedMemberAndHidesItAfterAuthorDeletes() throws Exception {
		final JsonNode created = createdResponse(postJson(comments(), developerCookie, body("requestId", UUID.randomUUID(),
			"content", "  @QA 확인해 주세요  ",
			"mentionUserIds", java.util.List.of(creator.getId(), creator.getId()))));

		assertThat(created.get("content").asString()).isEqualTo("@QA 확인해 주세요");
		assertThat(created.get("mentionUserIds").get(0).asLong()).isEqualTo(creator.getId());
		assertThat(created.get("authorName").asString()).isEqualTo(developer.getName());
		assertThat(jdbcTemplate.queryForObject(
			"SELECT notification_type FROM notifications WHERE recipient_user_id = ?",
			String.class, creator.getId())).isEqualTo("MENTIONED");
		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM notifications WHERE recipient_user_id = ? AND notification_type = 'MENTIONED'",
			Integer.class, developer.getId())).isZero();

		final JsonNode page = readResponse(getAs(pm, comments()));
		assertThat(page.get("items")).hasSize(1);
		assertThat(page.get("hasNext").asBoolean()).isFalse();

		expectError(patchJson(pm, body("content", "수정", "mentionUserIds", java.util.List.of()), comments() + "/" + created.get("id").asLong()),
			ErrorCode.TASK_COMMENT_FORBIDDEN);
		deleteAs(developerCookie, comments() + "/" + created.get("id").asLong()).andExpect(status().isNoContent());
		assertThat(readResponse(getAs(pm, comments())).get("items")).isEmpty();
		expectError(patchJson(developerCookie, body("content", "다시", "mentionUserIds", java.util.List.of()),
			comments() + "/" + created.get("id").asLong()), ErrorCode.TASK_COMMENT_NOT_FOUND);
	}

	@Test
	void rejectsBlankContentUnknownMentionAndOutsiderWriteWithoutSaving() throws Exception {
		postJson(comments(), developerCookie, body("requestId", UUID.randomUUID(), "content", "   ", "mentionUserIds", java.util.List.of()))
			.andExpect(status().isBadRequest());
		expectError(postJson(comments(), developerCookie, body("requestId", UUID.randomUUID(), "content", "호출", "mentionUserIds", java.util.List.of(outsider.getId()))),
			ErrorCode.INVALID_TASK_MENTION);
		expectError(postJson(comments(), loginAs(outsider), body("requestId", UUID.randomUUID(), "content", "열람자", "mentionUserIds", java.util.List.of())),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		expectError(postJson(comments(), loginAs(itExecutive), body("requestId", UUID.randomUUID(), "content", "경영진", "mentionUserIds", java.util.List.of())),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM task_comments", Integer.class)).isZero();
		assertThat(readResponse(getAs(loginAs(outsider), comments())).get("items")).isEmpty();
	}

	@Test
	void historyTimelineStaysAppendOnlyAndRecordsWorklog() throws Exception {
		patchJson(pm, body("content", "지울 수 없음"), "/api/projects/" + projectId + "/tasks/" + taskId + "/histories")
			.andExpect(status().isNotFound());
		deleteAs(pm, "/api/projects/" + projectId + "/tasks/" + taskId + "/histories")
			.andExpect(status().isNotFound());

		final long version = readResponse(getAs(developerCookie, "/api/projects/" + projectId + "/tasks/" + taskId))
			.get("version").asLong();
		putJson(developerCookie, body(
			"projectId", projectId,
			"content", "설계 검토",
			"progress", 20,
			"spentMinutes", 30,
			"completed", false,
			"taskVersion", version,
			"version", 0), "/api/me/worklogs/2026-12-05/tasks/" + taskId).andExpect(status().isOk());

		final JsonNode histories = readResponse(getAs(pm,
			"/api/projects/" + projectId + "/tasks/" + taskId + "/histories"));
		assertThat(histories.get("items").valueStream().map(item -> item.get("activityType").asString()).toList())
			.contains("WORKLOG_RECORDED");
		final Integer historyUpdates = jdbcTemplate.queryForObject(
			"SELECT count(*) FROM task_histories WHERE activity_type = 'WORKLOG_RECORDED'", Integer.class);
		assertThat(historyUpdates).isEqualTo(1);
	}

	private String comments() {
		return "/api/projects/" + projectId + "/tasks/" + taskId + "/comments";
	}

	private JsonNode createdResponse(final ResultActions actions) throws Exception {
		final MvcResult result = actions.andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}

	@Test
	void sameRequestIdRetryReturnsOriginalCommentAndRejectsDifferentContent() throws Exception {
		final String requestId = UUID.randomUUID().toString();
		final JsonNode first = createdResponse(postJson(comments(), developerCookie, body(
			"requestId", requestId, "content", "재전송 코멘트", "mentionUserIds", java.util.List.of())));
		final JsonNode replay = createdResponse(postJson(comments(), developerCookie, body(
			"requestId", requestId, "content", "재전송 코멘트", "mentionUserIds", java.util.List.of())));
		assertThat(replay).isEqualTo(first);
		expectError(postJson(comments(), developerCookie, body(
			"requestId", requestId, "content", "다른 코멘트", "mentionUserIds", java.util.List.of())),
			ErrorCode.REQUEST_ID_CONFLICT);
	}
}
