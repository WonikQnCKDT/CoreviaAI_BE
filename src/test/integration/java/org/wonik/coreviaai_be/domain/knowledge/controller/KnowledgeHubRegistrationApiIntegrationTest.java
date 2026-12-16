package org.wonik.coreviaai_be.domain.knowledge.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.AdditionalRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.entity.UserAdditionalRoleAssignment;
import org.wonik.global.user.repository.UserAdditionalRoleRepository;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KnowledgeHubRegistrationApiIntegrationTest extends ProjectApiTestSupport {

	private static final String MY_REGISTRATIONS = "/api/me/knowledge-hub/registrations";
	private static final String HUB_REGISTRATIONS = "/api/knowledge-hub/registrations";
	private static final String COMPANY_NOTES = "/api/knowledge-hub/company-notes";
	private static final String NOTES = "/api/me/notes";
	private static final String ME = "/api/auth/me";

	@Autowired
	private UserAdditionalRoleRepository additionalRoleRepository;

	private User hubAdmin;

	@Test
	@DisplayName("개인 노트는 등록 요청 후 관리자 승인으로 공개되고, 승인 버전 스냅샷이 남는다")
	void requestThenApprovePublishesSnapshot() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long noteId = noteId(devCookie, "지식", "# 공개 본문");

		final JsonNode pending = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)));
		assertThat(pending.get("status").asString()).isEqualTo("PENDING");
		final long registrationId = pending.get("id").asLong();

		final JsonNode approved = readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve", registrationId));
		assertThat(approved.get("status").asString()).isEqualTo("APPROVED");
		assertThat(approved.get("approvedVersionId").isNull()).isFalse();
		assertThat(approved.get("reviewedByUserId").asLong()).isEqualTo(hubAdmin.getId());
	}

	@Test
	@DisplayName("승인 뒤 원본을 고치면 재승인 대기로 표시되고, 재승인 전까지 공개 버전은 바뀌지 않는다")
	void editAfterApprovalKeepsPublishedVersionUntilReapproved() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long noteId = noteId(devCookie, "변경", "v1");
		final long registrationId = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)))
			.get("id").asLong();
		final long firstVersion = readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve",
			registrationId)).get("approvedVersionId").asLong();

		readResponse(patchJson(devCookie, body("content", "v2"), NOTES + "/{id}", noteId));
		final JsonNode changed = findRegistration(registrationId);
		assertThat(changed.get("changedAfterApproval").asBoolean()).isTrue();
		assertThat(changed.get("approvedVersionId").asLong()).isEqualTo(firstVersion);
		assertThat(changed.get("status").asString()).isEqualTo("APPROVED");

		final JsonNode reapproved = readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve",
			registrationId));
		assertThat(reapproved.get("changedAfterApproval").asBoolean()).isFalse();
		assertThat(reapproved.get("approvedVersionId").asLong()).isNotEqualTo(firstVersion);
	}

	@Test
	@DisplayName("중복 요청은 막고, 반려된 노트는 같은 등록을 다시 요청할 수 있다")
	void duplicateRejectedAndReRequest() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long noteId = noteId(devCookie, "반려", "본문");
		final long registrationId = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)))
			.get("id").asLong();
		expectError(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)),
			ErrorCode.KNOWLEDGE_REGISTRATION_DUPLICATED);

		final JsonNode rejected = readResponse(postWithBody(adminCookie(), HUB_REGISTRATIONS + "/{id}/reject",
			body("reason", "  개인 정보 포함  "), registrationId));
		assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
		assertThat(rejected.get("rejectReason").asString()).isEqualTo("개인 정보 포함");

		final JsonNode reRequested = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)));
		assertThat(reRequested.get("id").asLong()).isEqualTo(registrationId);
		assertThat(reRequested.get("status").asString()).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("본인이 요청한 노트는 본인이 승인할 수 없고, 관리자 역할이 없으면 승인할 수 없다")
	void selfApprovalAndNonAdminAreRejected() throws Exception {
		final Cookie adminCookie = adminCookie();
		final long noteId = noteId(adminCookie, "자기 승인", "본문");
		final long registrationId = createdResponse(postJson(MY_REGISTRATIONS, adminCookie, body("noteId", noteId)))
			.get("id").asLong();
		expectError(postEmpty(adminCookie, HUB_REGISTRATIONS + "/{id}/approve", registrationId),
			ErrorCode.KNOWLEDGE_SELF_APPROVAL_FORBIDDEN);

		expectError(postEmpty(loginAs(developer), HUB_REGISTRATIONS + "/{id}/approve", registrationId),
			ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED);
	}

	@Test
	@DisplayName("원본 노트를 지우면 등록도 함께 해제된다")
	void deletingOriginalUnregisters() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long noteId = noteId(devCookie, "삭제", "본문");
		final long registrationId = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)))
			.get("id").asLong();
		readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve", registrationId));

		deleteAs(devCookie, NOTES + "/{id}", noteId).andExpect(status().isNoContent());
		final JsonNode remaining = readResponse(getAs(adminCookie(), HUB_REGISTRATIONS));
		for (final JsonNode item : remaining) {
			assertThat(item.get("id").asLong()).isNotEqualTo(registrationId);
		}
	}

	@Test
	@DisplayName("공유 철회 시 허브 등록이 해제되고 원본은 유지된다")
	void revokingShareUnregistersButKeepsOriginal() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long noteId = noteId(devCookie, "공유 철회", "원본 본문");
		final long registrationId = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)))
			.get("id").asLong();
		readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve", registrationId));
		final long shareId = createdResponse(postJson(NOTES + "/" + noteId + "/shares", devCookie,
			body("shareType", "USER", "targetId", outsider.getId()))).get("id").asLong();
		deleteAs(devCookie, NOTES + "/{noteId}/shares/{shareId}", noteId, shareId)
			.andExpect(status().isNoContent());
		assertThat(readResponse(getAs(devCookie, NOTES + "/{id}", noteId)).get("content").asString())
			.isEqualTo("원본 본문");
		for (final JsonNode item : readResponse(getAs(adminCookie(), HUB_REGISTRATIONS))) {
			assertThat(item.get("id").asLong()).isNotEqualTo(registrationId);
		}
	}

	@Test
	@DisplayName("회사 노트는 관리자만 쓰고 모두 읽을 수 있으며, 개인 노트 목록에는 나오지 않는다")
	void companyNotesAreAdminWritableAndAllReadable() throws Exception {
		final JsonNode created = createdResponse(postJson(COMPANY_NOTES, adminCookie(),
			body("title", "전사 공지", "content", "본문")));
		final long companyNoteId = created.get("id").asLong();
		assertThat(created.get("versionNo").asInt()).isEqualTo(1);
		assertThat(created.get("readOnly").asBoolean()).isFalse();
		final JsonNode updated = readResponse(patchJson(adminCookie(), body("content", "# 개정"),
			COMPANY_NOTES + "/{id}", companyNoteId));
		assertThat(updated.get("versionNo").asInt()).isEqualTo(2);
		assertThat(updated.get("versionId").asLong()).isNotEqualTo(created.get("versionId").asLong());

		final JsonNode listed = readResponse(getAs(loginAs(developer), COMPANY_NOTES));
		boolean visible = false;
		for (final JsonNode item : listed) {
			if (item.get("id").asLong() == companyNoteId) {
				assertThat(item.get("versionId").asLong()).isEqualTo(updated.get("versionId").asLong());
				assertThat(item.get("content").asString()).isEqualTo("# 개정");
				assertThat(item.get("readOnly").asBoolean()).isTrue();
				visible = true;
			}
		}
		assertThat(visible).isTrue();

		expectError(postJson(COMPANY_NOTES, loginAs(developer), body("title", "x", "content", "x")),
			ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED);
		expectError(patchJson(loginAs(developer), body("content", "x"), COMPANY_NOTES + "/{id}", companyNoteId),
			ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED);

		final JsonNode personal = readResponse(getAs(adminCookie(), NOTES));
		for (final JsonNode item : personal.get("items")) {
			assertThat(item.get("id").asLong()).isNotEqualTo(companyNoteId);
		}
	}

	@Test
	@DisplayName("내 계정 응답에는 추가 역할이 담기고, 관리자가 아니면 빈 목록이다")
	void accountResponseIncludesAdditionalRoles() throws Exception {
		final JsonNode admin = readResponse(getAs(adminCookie(), ME));
		assertThat(admin.get("additionalRoles").get(0).asString()).isEqualTo(AdditionalRole.KNOWLEDGE_HUB_ADMIN.name());

		final JsonNode dev = readResponse(getAs(loginAs(developer), ME));
		assertThat(dev.get("additionalRoles").isEmpty()).isTrue();
	}

	// ----- 도우미 -----

	private Cookie adminCookie() throws Exception {
		if (hubAdmin == null) {
			hubAdmin = saveUser("hubadmin01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
			additionalRoleRepository.save(
				UserAdditionalRoleAssignment.of(hubAdmin.getId(), AdditionalRole.KNOWLEDGE_HUB_ADMIN));
		}
		return loginAs(hubAdmin);
	}

	private long noteId(final Cookie cookie, final String title, final String content) throws Exception {
		return createdResponse(postJson(NOTES, cookie, body("requestId", newRequestId(), "title", title, "content", content))).get("id").asLong();
	}

	private JsonNode findRegistration(final long registrationId) throws Exception {
		for (final JsonNode item : readResponse(getAs(adminCookie(), HUB_REGISTRATIONS))) {
			if (item.get("id").asLong() == registrationId) {
				return item;
			}
		}
		throw new AssertionError("등록이 없다: " + registrationId);
	}

	private ResultActions postEmpty(final Cookie cookie, final String url, final Object... uriVariables)
		throws Exception {
		return mockMvc.perform(post(url, uriVariables).cookie(cookie).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions postWithBody(final Cookie cookie, final String url, final Map<String, Object> requestBody,
		final Object... uriVariables) throws Exception {
		return mockMvc.perform(post(url, uriVariables).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
			.content(JsonMapper.builder().build().writeValueAsString(requestBody)));
	}

	private static JsonNode createdResponse(final ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return JsonMapper.builder().build().readTree(json).get("response");
	}
}
