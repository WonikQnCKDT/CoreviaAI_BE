package org.wonik.coreviaai_be.domain.feature.meeting.controller;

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

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** FR-DOC-03 액션아이템 → 업무 전환 HTTP 경계 검증(PM 전용, 회의록 version 낙관적 잠금, 전환 1회). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MeetingActionItemTaskApiIntegrationTest extends ProjectApiTestSupport {

	private static final String MEETINGS = PROJECTS + "/{projectId}/meetings";

	private long projectId;
	private long phaseId;
	private Cookie pm;
	private Cookie member;

	@BeforeEach
	void createProject() throws Exception {
		final Map<String, Object> project = validCreateBody("CONVERT-2026");
		project.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "MEETING"));
		projectId = createProject(project);
		pm = loginAs(creator);
		member = loginAs(developer);
		phaseId = phasesOf(pm, projectId).get(0).get("id").asLong();
	}

	@Test
	void pmConvertsActionItemIntoWbsTaskAndVersionMovesForward() throws Exception {
		final JsonNode meeting = createMeetingWithItem(developer.getId());
		final long meetingId = meeting.get("id").asLong();
		final long itemId = meeting.get("actionItems").get(0).get("id").asLong();

		final JsonNode converted = createdResponse(convert(pm, meetingId, itemId, 0, developer.getId(), "2027-01-15", phaseId));

		assertThat(converted.get("taskId").asLong()).isPositive();
		assertThat(converted.get("warnings")).hasSize(0);
		assertThat(converted.get("meeting").get("version").asLong()).isEqualTo(1);
		final JsonNode item = converted.get("meeting").get("actionItems").get(0);
		assertThat(item.get("status").asString()).isEqualTo("CONVERTED");
		assertThat(item.get("taskId").asLong()).isEqualTo(converted.get("taskId").asLong());
		assertThat(jdbcTemplate.queryForObject("SELECT name FROM wbs_tasks WHERE id = ?", String.class,
			converted.get("taskId").asLong())).isEqualTo("검토 자료 제출");
	}

	@Test
	void nonPmCannotConvertAndNoTaskIsCreated() throws Exception {
		final JsonNode meeting = createMeetingWithItem(developer.getId());

		convert(member, meeting.get("id").asLong(), meeting.get("actionItems").get(0).get("id").asLong(),
			0, developer.getId(), "2027-01-15", phaseId).andExpect(status().isForbidden());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM wbs_tasks", Integer.class)).isZero();
	}

	@Test
	void staleVersionAndSecondConversionAreConflictsWithoutExtraTask() throws Exception {
		final JsonNode meeting = createMeetingWithItem(developer.getId());
		final long meetingId = meeting.get("id").asLong();
		final long itemId = meeting.get("actionItems").get(0).get("id").asLong();
		createdResponse(convert(pm, meetingId, itemId, 0, developer.getId(), "2027-01-15", phaseId));

		expectError(convert(pm, meetingId, itemId, 0, developer.getId(), "2027-01-15", phaseId),
			ErrorCode.CONCURRENT_MODIFICATION);
		expectError(convert(pm, meetingId, itemId, 1, developer.getId(), "2027-01-15", phaseId),
			ErrorCode.ACTION_ITEM_NOT_CONVERTIBLE);

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM wbs_tasks", Integer.class)).isEqualTo(1);
	}

	@Test
	void unknownItemIsNotFoundAndInvalidInputIsRejectedBeforeAnyWrite() throws Exception {
		final JsonNode meeting = createMeetingWithItem(developer.getId());
		final long meetingId = meeting.get("id").asLong();
		final long itemId = meeting.get("actionItems").get(0).get("id").asLong();

		expectError(convert(pm, meetingId, 999_999L, 0, developer.getId(), "2027-01-15", phaseId),
			ErrorCode.ACTION_ITEM_NOT_FOUND);
		convertRaw(pm, meetingId, itemId, body("version", 0, "assigneeUserId", developer.getId(),
			"estimatedEffort", 1)).andExpect(status().isBadRequest());
		convertRaw(pm, meetingId, itemId, body("version", 0, "dueDate", "2027-01-15",
			"estimatedEffort", 0.05)).andExpect(status().isBadRequest());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM wbs_tasks", Integer.class)).isZero();
	}

	@Test
	void assigneeMustBeAProjectMember() throws Exception {
		final JsonNode meeting = createMeetingWithItem(developer.getId());

		expectError(convert(pm, meeting.get("id").asLong(), meeting.get("actionItems").get(0).get("id").asLong(),
			0, outsider.getId(), "2027-01-15", phaseId), ErrorCode.INVALID_TASK_ASSIGNEE);
	}

	/** 생성·전환 응답(201)의 response 본문을 읽는다. readResponse는 200만 받으므로 여기서 따로 확인한다. */
	private JsonNode createdResponse(final ResultActions actions) throws Exception {
		final MvcResult result = actions.andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}

	private JsonNode createMeetingWithItem(final Long assigneeUserId) throws Exception {
		final Map<String, Object> request = body(
			"requestId", UUID.randomUUID().toString(),
			"title", "전환 회의",
			"heldAt", "2026-11-24T00:00:00Z",
			"content", null,
			"attendees", List.of(),
			"decisions", List.of(),
			"actionItems", List.of(body("content", "검토 자료 제출", "assigneeUserId", assigneeUserId,
				"dueDate", "2027-01-15")));
		return createdResponse(postJson(MEETINGS.replace("{projectId}", String.valueOf(projectId)), member, request));
	}

	private ResultActions convert(final Cookie cookie, final long meetingId, final long itemId, final long version,
		final Long assigneeUserId, final String dueDate, final Long phase) throws Exception {
		return convertRaw(cookie, meetingId, itemId, body("requestId", newRequestId(), "version", version,
			"assigneeUserId", assigneeUserId,
			"dueDate", dueDate, "estimatedEffort", 2.5, "phaseId", phase));
	}

	private ResultActions convertRaw(final Cookie cookie, final long meetingId, final long itemId,
		final Map<String, Object> request) throws Exception {
		return postJson(MEETINGS.replace("{projectId}", String.valueOf(projectId)) + "/" + meetingId
			+ "/action-items/" + itemId + "/task", cookie, request);
	}
}
