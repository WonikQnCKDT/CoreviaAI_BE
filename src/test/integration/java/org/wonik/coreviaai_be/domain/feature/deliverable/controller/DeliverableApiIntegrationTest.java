package org.wonik.coreviaai_be.domain.feature.deliverable.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeliverableApiIntegrationTest extends ProjectApiTestSupport {

	private static final String TITLE = "요구사항 정의서";
	private static final String DESCRIPTION = "설명본문-알림금지";

	@Test
	@DisplayName("승인 요청은 승인 액터의 개인 TODO와 알림에만 보이고, 판정 뒤 사라지고 이전 버전은 남는다")
	void approvalRoutesToTodoAndKeepsVersions() throws Exception {
		final Cookie pm = loginAs(creator);
		final Cookie owner = loginAs(businessOwner);
		final Cookie developerCookie = loginAs(developer);
		final long projectId = createProject(validCreateBody("DLV-1"));
		final long phaseId = phasesOf(pm, projectId).get(0).get("id").asLong();

		final JsonNode created = created(postJson(url(projectId), pm, body(
			"title", "  " + TITLE + "  ",
			"description", DESCRIPTION,
			"phaseId", phaseId,
			"requestApproval", true)));
		final long deliverableId = created.get("id").asLong();
		final long requestId = created.get("latestRequest").get("id").asLong();
		assertThat(created.get("versions").size()).isEqualTo(1);
		assertThat(created.get("versions").get(0).get("versionNo").asInt()).isEqualTo(1);
		assertThat(created.get("latestRequestStatus").asString()).isEqualTo("PENDING");
		assertThat(created.get("phaseId").asLong()).isEqualTo(phaseId);
		assertThat(created.get("title").asString()).isEqualTo(TITLE);

		final String phase = PROJECTS + "/" + projectId + "/phases/" + phaseId;
		final JsonNode started = readResponse(postJson(phase + "/start", pm, body("requestId", newRequestId())));
		assertThat(started.get("status").asString()).isEqualTo("IN_PROGRESS");
		final JsonNode completed = readResponse(postJson(phase + "/complete", pm, body("requestId", newRequestId())));
		assertThat(completed.get("status").asString()).isEqualTo("COMPLETED");

		final JsonNode todo = approvalOf(owner);
		assertThat(todo.get("id").asLong()).isEqualTo(requestId);
		assertThat(todo.get("projectId").asLong()).isEqualTo(projectId);
		assertThat(todo.get("deliverableId").asLong()).isEqualTo(deliverableId);
		assertThat(todo.get("title").asString()).isEqualTo(TITLE);
		assertThat(todo.get("done").asBoolean()).isFalse();
		assertThat(todo.get("dueDate").isNull()).isTrue();
		assertThat(todo.get("taskStatus").isNull()).isTrue();
		assertThat(approvalOf(pm)).isNull();
		assertThat(approvalOf(developerCookie)).isNull();
		assertThat(approvalsWhenDone(owner)).isEmpty();

		final JsonNode notification = notificationOf(owner, deliverableId);
		assertThat(notification.get("notificationType").asString()).isEqualTo("APPROVAL_REQUESTED");
		assertThat(notification.get("targetType").asString()).isEqualTo("DELIVERABLE");
		assertThat(notification.get("targetId").asLong()).isEqualTo(deliverableId);
		assertThat(notification.get("messageKey").asString()).isEqualTo("notification.approvalRequested");
		assertThat(notification.get("messageParams").size()).isEqualTo(1);
		assertThat(notification.get("messageParams").get("deliverableTitle").asString()).isEqualTo(TITLE);
		assertThat(notification.get("messageParams").has("comment")).isFalse();
		assertThat(notificationOf(pm, deliverableId)).isNull();

		expectError(postJson(decisionUrl(projectId, requestId), developerCookie, body("decision", "APPROVE")),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		expectError(postJson(decisionUrl(projectId, requestId), pm, body("decision", "APPROVE")),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);

		final JsonNode decided = readResponse(postJson(decisionUrl(projectId, requestId), owner,
			body("decision", "APPROVE", "comment", "  승인 의견  ")));
		assertThat(decided.get("status").asString()).isEqualTo("APPROVED");
		assertThat(decided.get("histories").get(0).get("action").asString()).isEqualTo("APPROVE");
		assertThat(decided.get("histories").get(0).get("comment").asString()).isEqualTo("승인 의견");
		assertThat(approvalOf(owner)).isNull();

		created(postJson(url(projectId) + "/" + deliverableId + "/versions", pm,
			body("requestId", UUID.randomUUID(), "comment", "두번째 버전", "requestApproval", false)));
		final JsonNode detail = readResponse(getAs(pm, url(projectId) + "/{deliverableId}", deliverableId));
		assertThat(detail.get("versions").size()).isEqualTo(2);
		assertThat(detail.get("versions").get(0).get("versionNo").asInt()).isEqualTo(1);
		assertThat(detail.get("versions").get(1).get("versionNo").asInt()).isEqualTo(2);
		assertThat(detail.get("versions").get(1).get("comment").asString()).isEqualTo("두번째 버전");
		assertThat(detail.get("latestRequestStatus").asString()).isEqualTo("APPROVED");
	}

	@Test
	@DisplayName("같은 requestId 버전 추가 재전송은 최초 응답을 돌려주고 버전을 다시 만들지 않으며, 다른 입력은 409")
	void retryWithSameRequestIdReplaysVersionWithoutDuplicatingIt() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = createProject(validCreateBody("DLV-REPLAY"));
		final long phaseId = phasesOf(pm, projectId).get(0).get("id").asLong();
		final long deliverableId = created(postJson(url(projectId), pm, body(
			"title", TITLE,
			"description", DESCRIPTION,
			"phaseId", phaseId,
			"requestApproval", false))).get("id").asLong();
		final String requestId = UUID.randomUUID().toString();
		final String versionUrl = url(projectId) + "/" + deliverableId + "/versions";

		final JsonNode first = created(postJson(versionUrl, pm,
			body("requestId", requestId, "comment", "재전송 버전", "requestApproval", false)));
		final JsonNode replay = created(postJson(versionUrl, pm,
			body("requestId", requestId, "comment", "재전송 버전", "requestApproval", false)));
		assertThat(replay).isEqualTo(first);
		final JsonNode detail = readResponse(getAs(pm, url(projectId) + "/{deliverableId}", deliverableId));
		assertThat(detail.get("versions").size()).isEqualTo(2);

		expectError(postJson(versionUrl, pm,
			body("requestId", requestId, "comment", "다른 버전", "requestApproval", false)), ErrorCode.REQUEST_ID_CONFLICT);
	}

	@Test
	@DisplayName("승인 액터를 가진 요청자는 자신의 요청을 판정할 수 없고, 다른 보유자는 판정한다")
	void holderCannotApproveOwnRequest() throws Exception {
		final User reviewer = saveUser("owner02", USER_PASSWORD, SystemRole.USER, salesTeam.getId());
		final Map<String, Object> project = validCreateBody("DLV-SELF");
		project.put("members", List.of(
			member(developer.getId(), "DEVELOPER"),
			member(businessOwner.getId(), "BUSINESS_OWNER"),
			member(reviewer.getId(), "BUSINESS_OWNER")));
		final long projectId = createProject(project);
		final Cookie requester = loginAs(businessOwner);
		final Cookie approver = loginAs(reviewer);
		final Cookie developerCookie = loginAs(developer);

		final JsonNode created = created(postJson(url(projectId), requester,
			body("title", TITLE, "requestApproval", true)));
		final long requestId = created.get("latestRequest").get("id").asLong();
		final long deliverableId = created.get("id").asLong();

		assertThat(approvalOf(requester)).isNull();
		assertThat(approvalOf(approver).get("deliverableId").asLong()).isEqualTo(deliverableId);
		expectError(postJson(decisionUrl(projectId, requestId), developerCookie, body("decision", "APPROVE")),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		expectError(postJson(decisionUrl(projectId, requestId), requester, body("decision", "APPROVE", "comment", "자기승인")),
			ErrorCode.DELIVERABLE_APPROVAL_FORBIDDEN);

		final JsonNode decided = readResponse(postJson(decisionUrl(projectId, requestId), approver,
			body("decision", "APPROVE", "comment", "다른 보유자 승인")));
		assertThat(decided.get("status").asString()).isEqualTo("APPROVED");
		assertThat(approvalOf(approver)).isNull();
		assertThat(notificationOf(approver, deliverableId).get("targetType").asString()).isEqualTo("DELIVERABLE");
		assertThat(notificationOf(requester, deliverableId)).isNull();
		final String approverBody = getAs(approver, "/api/notifications").andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		assertThat(approverBody).doesNotContain("자기승인");
	}

	@Test
	@DisplayName("대기 요청은 하나이고, 반려·취소는 TODO에서 빼며, 승인 액터가 없으면 요청할 수 없다")
	void pendingRejectCancelAndMissingApprover() throws Exception {
		final Cookie pm = loginAs(creator);
		final Cookie owner = loginAs(businessOwner);
		final Cookie developerCookie = loginAs(developer);
		final long projectId = createProject(validCreateBody("DLV-FLOW"));
		final JsonNode created = created(postJson(url(projectId), pm,
			body("title", TITLE, "requestApproval", true)));
		final long deliverableId = created.get("id").asLong();
		final long requestId = created.get("latestRequest").get("id").asLong();

		expectError(postJson(url(projectId) + "/" + deliverableId + "/approval-requests", pm, Map.of()),
			ErrorCode.DELIVERABLE_APPROVAL_PENDING);
		expectError(postJson(url(projectId) + "/" + deliverableId + "/versions", pm,
			body("requestId", UUID.randomUUID(), "comment", "대기 중", "requestApproval", true)), ErrorCode.DELIVERABLE_APPROVAL_PENDING);
		assertThat(approvalOf(owner)).isNotNull();

		expectError(postJson(cancelUrl(projectId, requestId), developerCookie, Map.of()),
			ErrorCode.DELIVERABLE_APPROVAL_FORBIDDEN);
		expectError(postJson(cancelUrl(projectId, requestId), owner, Map.of()),
			ErrorCode.DELIVERABLE_APPROVAL_FORBIDDEN);
		final JsonNode cancelled = readResponse(postJson(cancelUrl(projectId, requestId), pm, Map.of()));
		assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
		assertThat(approvalOf(owner)).isNull();

		final JsonNode again = created(postJson(url(projectId) + "/" + deliverableId + "/approval-requests", developerCookie, Map.of()));
		final long secondId = again.get("id").asLong();
		final JsonNode rejected = readResponse(postJson(decisionUrl(projectId, secondId), owner,
			body("decision", "REJECT", "comment", "반려의견-알림금지")));
		assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
		assertThat(rejected.get("histories").get(0).get("comment").asString()).isEqualTo("반려의견-알림금지");
		assertThat(approvalOf(owner)).isNull();
		final String notified = getAs(owner, "/api/notifications").andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		assertThat(notified).contains("APPROVAL_REQUESTED").doesNotContain("반려의견-알림금지").doesNotContain(DESCRIPTION);

		expectError(getAs(pm, url(projectId) + "/{deliverableId}", 999_999L), ErrorCode.DELIVERABLE_NOT_FOUND);
		expectError(postJson(decisionUrl(projectId, secondId), owner, body("decision", "APPROVE")),
			ErrorCode.INVALID_DELIVERABLE);

		jdbcTemplate.update("update project_phases set gate_approver_actor = null where project_id = ?", projectId);
		expectError(postJson(url(projectId) + "/" + deliverableId + "/approval-requests", pm, Map.of()),
			ErrorCode.DELIVERABLE_APPROVER_MISSING);
		final JsonNode withoutApproval = created(postJson(url(projectId), pm, body("title", "승인 없는 산출물")));
		assertThat(withoutApproval.get("latestRequest").isNull()).isTrue();
		assertThat(withoutApproval.get("versions").size()).isEqualTo(1);

		final Map<String, Object> off = validCreateBody("DLV-OFF");
		off.put("features", List.of("WBS"));
		off.put("gateApproverActor", null);
		final long disabledId = createProject(off);
		expectError(postJson(url(disabledId), pm, body("title", TITLE)), ErrorCode.FEATURE_DISABLED);
		expectError(getAs(pm, url(disabledId)), ErrorCode.FEATURE_DISABLED);
	}

	private static String url(final long projectId) {
		return PROJECTS + "/" + projectId + "/deliverables";
	}

	private static String decisionUrl(final long projectId, final long requestId) {
		return url(projectId) + "/approval-requests/" + requestId + "/decision";
	}

	private static String cancelUrl(final long projectId, final long requestId) {
		return url(projectId) + "/approval-requests/" + requestId + "/cancel";
	}

	private JsonNode created(final org.springframework.test.web.servlet.ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return jsonMapper.readTree(json).get("response");
	}

	private JsonNode approvalOf(final Cookie cookie) throws Exception {
		return readResponse(getAs(cookie, "/api/me/todos?size=100")).get("items").valueStream()
			.filter(item -> "DELIVERABLE_APPROVAL".equals(item.get("source").asString()))
			.findFirst()
			.orElse(null);
	}

	private List<JsonNode> approvalsWhenDone(final Cookie cookie) throws Exception {
		return readResponse(getAs(cookie, "/api/me/todos?done=true&size=100")).get("items").valueStream()
			.filter(item -> "DELIVERABLE_APPROVAL".equals(item.get("source").asString()))
			.toList();
	}

	private JsonNode notificationOf(final Cookie cookie, final long deliverableId) throws Exception {
		return readResponse(getAs(cookie, "/api/notifications?size=100")).get("items").valueStream()
			.filter(item -> "APPROVAL_REQUESTED".equals(item.get("notificationType").asString())
				&& item.get("targetId") != null && !item.get("targetId").isNull()
				&& item.get("targetId").asLong() == deliverableId)
			.findFirst()
			.orElse(null);
	}
}
