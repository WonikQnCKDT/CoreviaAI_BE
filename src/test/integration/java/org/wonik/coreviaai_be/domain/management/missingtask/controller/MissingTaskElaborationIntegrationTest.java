package org.wonik.coreviaai_be.domain.management.missingtask.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.wonik.aiserver.llm.ChatModels;
import org.wonik.aiserver.llm.GovernedChatModel;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditLog;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * FR-TSK-11 누락 의심 조회와 요청형 업무 구체화. LLM은 테스트 빈으로 바꾸고 실제 모델은 호출하지 않는다.
 */
@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MissingTaskElaborationIntegrationTest extends ProjectApiTestSupport {

	private static final String DRAFT_JSON = """
		{"goal":"정리된 목표","deliverable":"결과물","completionConditions":"조건","questions":["일정은?"]}
		""";

	private User qa;
	private long projectId;
	private Cookie pm;
	private Cookie developerCookie;

	@BeforeEach
	void createProject() throws Exception {
		qa = saveUser("qa146", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final Map<String, Object> body = validCreateBody("TSK-146");
		body.put("actors", List.of("PM", "BUSINESS_OWNER", "DEVELOPER", "QA"));
		body.put("members", List.of(
			member(developer.getId(), "DEVELOPER"),
			member(qa.getId(), "QA"),
			member(businessOwner.getId(), "BUSINESS_OWNER")));
		projectId = createProject(body);
		pm = loginAs(creator);
		developerCookie = loginAs(developer);
	}

	@Test
	@DisplayName("개발자는 본인 담당 누락만 보고 PM은 둘 다 본다. 프로젝트 밖 사용자는 목록이 거절된다")
	void memberSeesOwnMissingTaskAndPmSeesBoth() throws Exception {
		final long own = createTask(pm, "개발자 업무", developer.getId(), "비밀본문", null);
		final long other = createTask(pm, "QA 업무", qa.getId(), "다른 본문", null);
		final long unassigned = createTask(pm, "미배정 업무", null, null, null);
		jdbcTemplate.update("update wbs_tasks set end_date = null where id in (?, ?)", own, other);

		expectError(getAs(loginAs(outsider), "/api/projects/{projectId}/missing-tasks", projectId),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);

		final JsonNode developerPage = readResponse(
			getAs(developerCookie, "/api/projects/{projectId}/missing-tasks", projectId));
		assertThat(developerPage.get("items")).hasSize(1);
		assertThat(developerPage.get("items").get(0).get("reason").asString()).isEqualTo("MISSING_ASSIGNEE_OR_DUE");
		assertThat(developerPage.get("items").get(0).get("targetType").asString()).isEqualTo("TASK");
		assertThat(developerPage.get("items").get(0).get("targetId").asLong()).isEqualTo(own);
		final JsonNode taskMeetingId = developerPage.get("items").get(0).get("meetingId");
		assertThat(taskMeetingId == null || taskMeetingId.isNull()).isTrue();
		assertThat(developerPage.get("items").get(0).get("projectId").asLong()).isEqualTo(projectId);
		assertThat(developerPage.get("items").get(0).get("assigneeUserId").asLong()).isEqualTo(developer.getId());

		final JsonNode pmPage = readResponse(getAs(pm, "/api/projects/{projectId}/missing-tasks", projectId));
		assertThat(pmPage.get("items").valueStream().map(item -> item.get("targetId").asLong()).toList())
			.containsExactlyInAnyOrder(own, other, unassigned);

		final Integer rows = jdbcTemplate.queryForObject(
			"select count(*) from notifications where recipient_user_id = ? and notification_type = 'MISSING_TASK'",
			Integer.class,
			developer.getId());
		assertThat(rows).isEqualTo(1);
		final JsonNode notifications = readResponse(getAs(developerCookie, "/api/notifications"));
		assertThat(notifications.get("items").valueStream()
			.filter(item -> "MISSING_TASK".equals(item.get("notificationType").asString()))
			.toList()).singleElement().satisfies(item -> {
				assertThat(item.get("messageKey").asString()).isEqualTo("notification.missingTask");
				assertThat(item.get("targetId").asLong()).isEqualTo(own);
				assertThat(item.get("messageParams").toString()).doesNotContain("비밀본문");
			});

		readResponse(getAs(developerCookie, "/api/projects/{projectId}/missing-tasks", projectId));
		final Integer rowsAgain = jdbcTemplate.queryForObject(
			"select count(*) from notifications where recipient_user_id = ? and notification_type = 'MISSING_TASK'",
			Integer.class,
			developer.getId());
		assertThat(rowsAgain).isEqualTo(1);
	}

	@Test
	@DisplayName("액션아이템 누락은 그 항목이 속한 회의 id를 함께 돌려준다")
	void actionItemFindingIncludesMeetingId() throws Exception {
		final Map<String, Object> project = validCreateBody("TSK-146-LINK");
		project.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "MEETING"));
		final long meetingProject = createProject(project);
		final Cookie cookie = loginAs(creator);
		final Map<String, Object> request = body(
			"requestId", UUID.randomUUID().toString(),
			"title", "누락 회의",
			"heldAt", "2026-11-24T00:00:00Z",
			"content", null,
			"attendees", List.of(),
			"decisions", List.of(),
			"actionItems", List.of(body("content", "후속 확인", "assigneeUserId", developer.getId(), "dueDate", "2027-01-15")));
		final MvcResult created = postJson("/api/projects/" + meetingProject + "/meetings", cookie, request)
			.andExpect(status().isCreated())
			.andReturn();
		final JsonNode meeting = jsonMapper.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
		final long meetingId = meeting.get("id").asLong();
		final long itemId = meeting.get("actionItems").get(0).get("id").asLong();

		final JsonNode page = readResponse(getAs(cookie, "/api/projects/{projectId}/missing-tasks", meetingProject));
		assertThat(page.get("items").valueStream()
			.filter(item -> "ACTION_ITEM".equals(item.get("targetType").asString()))
			.toList()).singleElement().satisfies(item -> {
				assertThat(item.get("targetId").asLong()).isEqualTo(itemId);
				assertThat(item.get("meetingId").asLong()).isEqualTo(meetingId);
				assertThat(item.get("reason").asString()).isEqualTo("ACTION_ITEM_UNREGISTERED");
			});
	}

	@Test
	@DisplayName("수락 전에는 설명이 그대로고, 수락한 칸만 바뀌며 거절은 업무를 바꾸지 않는다")
	void acceptChangesOnlyAcceptedFieldsAndRejectLeavesTask() throws Exception {
		final long taskId = createTask(pm, "구체화 업무", developer.getId(), "before-desc", "before-criteria");
		final long otherTask = createTask(pm, "QA 업무", qa.getId(), "qa-desc", "qa-criteria");
		assertTaskText(taskId, "before-desc", "before-criteria");

		final long rejectedId = requestDraft(developerCookie, taskId);
		assertTaskText(taskId, "before-desc", "before-criteria");
		postJson(taskRoot(taskId) + "/elaborations/" + rejectedId + "/reject", developerCookie, body())
			.andExpect(status().isOk());
		assertTaskText(taskId, "before-desc", "before-criteria");

		final long draftId = requestDraft(developerCookie, taskId);
		assertTaskText(taskId, "before-desc", "before-criteria");
		final JsonNode accepted = readResponse(postJson(
			taskRoot(taskId) + "/elaborations/" + draftId + "/accept",
			developerCookie,
			body("description", "accepted-desc")));
		assertThat(accepted.get("status").asString()).isEqualTo("ACCEPTED");
		assertThat(accepted.get("goal").asString()).isEqualTo("정리된 목표");
		assertThat(accepted.get("questions").get(0).asString()).isEqualTo("일정은?");
		assertTaskText(taskId, "accepted-desc", "before-criteria");

		final AuditLog requested = auditLogs(AuditAction.AI_TASK_ELABORATION_REQUESTED).get(0);
		assertThat(requested.getActorUserId()).isEqualTo(developer.getId());
		assertThat(requested.getTargetId()).isEqualTo(taskId);
		assertThat(requested.getDetails()).doesNotContain("before-desc").doesNotContain("정리된 목표");

		final AuditLog acceptLog = auditLogs(AuditAction.AI_TASK_ELABORATION_ACCEPTED).get(0);
		assertThat(acceptLog.getActorUserId()).isEqualTo(developer.getId());
		assertThat(acceptLog.getDetails()).contains("taskId").contains("description");
		assertThat(acceptLog.getDetails()).doesNotContain("accepted-desc").doesNotContain("before-criteria");
		assertThat(acceptLog.getDetails()).doesNotContain("completionCriteria");

		final AuditLog rejectLog = auditLogs(AuditAction.AI_TASK_ELABORATION_REJECTED).get(0);
		assertThat(rejectLog.getActorUserId()).isEqualTo(developer.getId());
		assertThat(rejectLog.getDetails()).contains("taskId");
		assertThat(rejectLog.getDetails()).doesNotContain("정리된 목표").doesNotContain("before-desc");

		expectError(postJson(taskRoot(taskId) + "/elaboration", loginAs(outsider), body()),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		expectError(postJson(taskRoot(otherTask) + "/elaboration", developerCookie, body()),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		assertTaskText(otherTask, "qa-desc", "qa-criteria");
	}

	@Test
	@DisplayName("AI 문장을 그대로 모두 수락하면 수정 아님, 고치거나 한 칸만 수락하면 수정으로 남긴다(NFR-11)")
	void acceptRecordsWhetherProposalWasModified() throws Exception {
		final long taskId = createTask(pm, "수정률 업무", developer.getId(), "before", "before");
		assertThat(acceptAndReadModified(taskId,
			body("description", "정리된 목표\n결과물", "completionCriteria", "조건"))).isFalse();
		assertThat(acceptAndReadModified(taskId,
			body("description", "정리된 목표\n결과물 보완", "completionCriteria", "조건"))).isTrue();
		assertThat(acceptAndReadModified(taskId, body("completionCriteria", "조건"))).isTrue();
	}

	private Boolean acceptAndReadModified(final long taskId, final Map<String, Object> request) throws Exception {
		final long draftId = requestDraft(developerCookie, taskId);
		postJson(taskRoot(taskId) + "/elaborations/" + draftId + "/accept", developerCookie, request)
			.andExpect(status().isOk());
		return jdbcTemplate.queryForObject("select modified from task_elaboration_drafts where id = ?", Boolean.class, draftId);
	}

	private void assertTaskText(final long taskId, final String description, final String criteria) throws Exception {
		final JsonNode task = readResponse(
			getAs(developerCookie, "/api/projects/{projectId}/tasks/{taskId}", projectId, taskId));
		assertThat(task.get("description").asString()).isEqualTo(description);
		assertThat(task.get("completionCriteria").asString()).isEqualTo(criteria);
	}

	private long requestDraft(final Cookie cookie, final long taskId) throws Exception {
		final JsonNode draft = readResponse(postJson(taskRoot(taskId) + "/elaboration", cookie, body()));
		assertThat(draft.get("status").asString()).isEqualTo("DRAFT");
		return draft.get("id").asLong();
	}

	private String taskRoot(final long taskId) {
		return "/api/projects/" + projectId + "/tasks/" + taskId;
	}

	private long createTask(
		final Cookie cookie,
		final String name,
		final Long assigneeUserId,
		final String description,
		final String completionCriteria
	) throws Exception {
		return readResponse(postJson("/api/projects/" + projectId + "/wbs/tasks", cookie, body("requestId", UUID.randomUUID(),
			"name", name,
			"description", description,
			"assigneeUserId", assigneeUserId,
			"startDate", "2026-12-01",
			"endDate", "2026-12-10",
			"completionCriteria", completionCriteria
		))).get("taskId").asLong();
	}

	@TestConfiguration
	static class FakeLlmConfig {

		@Bean(name = "governedChatModel")
		@Primary
		GovernedChatModel governedChatModel() {
			final ChatModel delegate = prompt -> ChatModels.reply(DRAFT_JSON);
			// 빈 이름이 컴포넌트와 같아서 이 정의가 실제 모델을 대체한다.
			// 반환 타입이 ChatModel이면 챗봇이 주입하는 GovernedChatModel이 사라진다.
			return new GovernedChatModel(delegate, null, null, null, null, null, null) {
				@Override
				public ChatResponse call(final Prompt prompt) {
					return ChatModels.reply(DRAFT_JSON);
				}
			};
		}
	}
}
