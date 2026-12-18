package org.wonik.coreviaai_be.domain.knowledge.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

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
class KnowledgeHubBrowseApiIntegrationTest extends ProjectApiTestSupport {

	private static final String MY_REGISTRATIONS = "/api/me/knowledge-hub/registrations";
	private static final String HUB_REGISTRATIONS = "/api/knowledge-hub/registrations";
	private static final String ENTRIES = "/api/knowledge-hub/entries";
	private static final String NOTES = "/api/me/notes";

	@Autowired
	private UserAdditionalRoleRepository additionalRoleRepository;

	private User hubAdmin;

	@Test
	@DisplayName("승인된 버전만 열람·검색되고, 원본을 고쳐도 재승인 전에는 공개 본문이 바뀌지 않는다")
	void browseShowsApprovedSnapshotOnly() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long noteId = noteId(devCookie, "Alpha 가이드", "alpha 본문");
		final long registrationId = requestAndApprove(devCookie, noteId);

		final JsonNode listed = readResponse(getAs(loginAs(outsider), ENTRIES));
		assertThat(contentsOf(listed.get("items"))).contains("alpha 본문");

		final JsonNode searched = readResponse(getAs(loginAs(outsider), ENTRIES + "?q={q}", "ALPHA"));
		assertThat(contentsOf(searched.get("items"))).contains("alpha 본문");
		final JsonNode bodySearched = readResponse(getAs(loginAs(outsider), ENTRIES + "?q={q}", "본문"));
		assertThat(contentsOf(bodySearched.get("items"))).contains("alpha 본문");
		assertThat(readResponse(getAs(loginAs(outsider), ENTRIES + "?q={q}", "zzz-없음")).get("items").isEmpty())
			.isTrue();

		readResponse(patchJson(devCookie, body("content", "beta 본문"), NOTES + "/{id}", noteId));
		final JsonNode still = readResponse(getAs(loginAs(outsider), ENTRIES + "/{id}", registrationId));
		assertThat(still.get("content").asString()).isEqualTo("alpha 본문");
	}

	@Test
	@DisplayName("재승인하면 새 버전이 공개되고, 버전 이력에 승인 시점 스냅샷이 모두 남는다")
	void reapprovalPublishesNewVersionWithHistory() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long noteId = noteId(devCookie, "이력", "v1 본문");
		final long registrationId = requestAndApprove(devCookie, noteId);

		readResponse(patchJson(devCookie, body("content", "v2 본문"), NOTES + "/{id}", noteId));
		readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve", registrationId));

		final JsonNode published = readResponse(getAs(loginAs(outsider), ENTRIES + "/{id}", registrationId));
		assertThat(published.get("content").asString()).isEqualTo("v2 본문");
		assertThat(published.get("versionNo").asInt()).isEqualTo(2);

		final JsonNode history = readResponse(getAs(loginAs(outsider), ENTRIES + "/{id}/versions", registrationId));
		assertThat(history.size()).isEqualTo(2);
		assertThat(history.get(0).get("content").asString()).isEqualTo("v2 본문");
		assertThat(history.get(1).get("content").asString()).isEqualTo("v1 본문");
	}

	@Test
	@DisplayName("대기 중이거나 공개가 거둬진 항목은 열람할 수 없다")
	void pendingAndRevokedAreHidden() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long pendingNoteId = noteId(devCookie, "대기", "대기 본문");
		final long pendingId = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", pendingNoteId)))
			.get("id").asLong();
		expectError(getAs(loginAs(outsider), ENTRIES + "/{id}", pendingId), ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND);

		final long revokedNoteId = noteId(devCookie, "공개 취소", "취소 본문");
		final long revokedId = requestAndApprove(devCookie, revokedNoteId);
		readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/revoke", revokedId));
		expectError(getAs(loginAs(outsider), ENTRIES + "/{id}", revokedId), ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND);
		assertThat(contentsOf(readResponse(getAs(loginAs(outsider), ENTRIES)).get("items"))).doesNotContain("취소 본문", "대기 본문");
	}

	@Test
	@DisplayName("열람은 활성 사용자가 해야 하며, 로그인하지 않으면 접근할 수 없다")
	void browseRequiresAuthentication() throws Exception {
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(ENTRIES))
			.andExpect(status().isUnauthorized());
	}

	// ----- 도우미 -----

	private long requestAndApprove(final Cookie devCookie, final long noteId) throws Exception {
		final long registrationId = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)))
			.get("id").asLong();
		readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve", registrationId));
		return registrationId;
	}

	private Cookie adminCookie() throws Exception {
		if (hubAdmin == null) {
			hubAdmin = saveUser("browseadmin01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
			additionalRoleRepository.save(
				UserAdditionalRoleAssignment.of(hubAdmin.getId(), AdditionalRole.KNOWLEDGE_HUB_ADMIN));
		}
		return loginAs(hubAdmin);
	}

	private long noteId(final Cookie cookie, final String title, final String content) throws Exception {
		return createdResponse(postJson(NOTES, cookie, body("requestId", newRequestId(), "title", title, "content", content))).get("id").asLong();
	}

	private static java.util.List<String> contentsOf(final JsonNode nodes) {
		final java.util.List<String> contents = new java.util.ArrayList<>();
		for (final JsonNode node : nodes) {
			contents.add(node.get("content").asString());
		}
		return contents;
	}

	private ResultActions postEmpty(final Cookie cookie, final String url, final Object... uriVariables)
		throws Exception {
		return mockMvc.perform(post(url, uriVariables).cookie(cookie).contentType(MediaType.APPLICATION_JSON));
	}

	private static JsonNode createdResponse(final ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return JsonMapper.builder().build().readTree(json).get("response");
	}
}
