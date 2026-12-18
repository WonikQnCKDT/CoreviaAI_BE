package org.wonik.coreviaai_be.domain.feature.note.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 노트 공유(FR-PSN-05): 읽기 전용, 요청마다 권한 판정, 프로젝트 멤버 공유의 즉시 반영. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NoteShareApiIntegrationTest extends ProjectApiTestSupport {

	private static final String NOTES = "/api/me/notes";
	private static final String SHARED = "/api/me/shared-notes";

	@Test
	@DisplayName("사용자에게 공유하면 읽을 수 있고, 수정·삭제·내보내기·링크·공유 관리는 소유자만 가능하다")
	void userShareIsReadOnly() throws Exception {
		final Cookie owner = loginAs(developer);
		final Cookie sharee = loginAs(outsider);
		final long noteId = createNote(owner, "설계 메모");

		final JsonNode share = createdResponse(postJson(shares(noteId), owner,
			body("shareType", "USER", "targetId", outsider.getId())));
		assertThat(share.get("shareType").asString()).isEqualTo("USER");
		assertThat(share.get("targetName").asString()).isEqualTo(outsider.getName());

		final JsonNode read = readResponse(getAs(sharee, NOTES + "/{id}", noteId));
		assertThat(read.get("readOnly").asBoolean()).isTrue();
		assertThat(read.get("folderId").isNull()).isTrue();
		assertThat(read.get("title").asString()).isEqualTo("설계 메모");

		final JsonNode listed = readResponse(getAs(sharee, SHARED));
		assertThat(listed.get("items").get(0).get("id").asLong()).isEqualTo(noteId);
		assertThat(listed.get("items").get(0).get("ownerName").asString()).isEqualTo(developer.getName());

		expectError(patchJson(sharee, body("title", "변경"), NOTES + "/{id}", noteId), ErrorCode.NOTE_READ_ONLY);
		expectError(deleteAs(sharee, NOTES + "/{id}", noteId), ErrorCode.NOTE_READ_ONLY);
		expectError(getAs(sharee, NOTES + "/{id}/export", noteId), ErrorCode.NOTE_READ_ONLY);
		expectError(postJson(links(noteId), sharee, body("targetType", "MILESTONE", "targetId", 1L)),
			ErrorCode.NOTE_NOT_FOUND);
		expectError(getAs(sharee, shares(noteId)), ErrorCode.NOTE_NOT_FOUND);
		expectError(postJson(shares(noteId), sharee, body("shareType", "USER", "targetId", developer.getId())),
			ErrorCode.NOTE_NOT_FOUND);

		final JsonNode ownerView = readResponse(getAs(owner, NOTES + "/{id}", noteId));
		assertThat(ownerView.get("readOnly").asBoolean()).isFalse();
		assertThat(ownerView.get("folderId").isNull()).isFalse();
		assertThat(auditLogs(AuditAction.NOTE_SHARE_ADDED)).hasSize(1);
	}

	@Test
	@DisplayName("공유를 해제하면 읽기 권한이 바로 사라지고 감사 로그가 남는다")
	void revokeRemovesAccessImmediately() throws Exception {
		final Cookie owner = loginAs(developer);
		final Cookie sharee = loginAs(outsider);
		final long noteId = createNote(owner, "해제 대상");
		final long shareId = createdResponse(postJson(shares(noteId), owner,
			body("shareType", "USER", "targetId", outsider.getId()))).get("id").asLong();
		getAs(sharee, NOTES + "/{id}", noteId).andExpect(status().isOk());

		deleteAs(owner, shares(noteId) + "/{id}", shareId).andExpect(status().isNoContent());

		expectError(getAs(sharee, NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);
		assertThat(readResponse(getAs(sharee, SHARED)).get("items").size()).isZero();
		expectError(deleteAs(owner, shares(noteId) + "/{id}", shareId), ErrorCode.NOTE_SHARE_NOT_FOUND);
		assertThat(auditLogs(AuditAction.NOTE_SHARE_REMOVED)).hasSize(1);
	}

	@Test
	@DisplayName("공유 대상은 본인, 관리자 계정, 중복, 멤버가 아닌 프로젝트를 거부하고 비활성 사용자를 제외한다")
	void shareTargetsAreValidated() throws Exception {
		final Cookie owner = loginAs(developer);
		final long noteId = createNote(owner, "대상 검증");

		expectError(postJson(shares(noteId), owner, body("shareType", "USER", "targetId", developer.getId())),
			ErrorCode.NOTE_SHARE_SELF_NOT_ALLOWED);
		expectError(postJson(shares(noteId), owner, body("shareType", "USER", "targetId", itExecutive.getId())),
			ErrorCode.NOTE_SHARE_TARGET_NOT_FOUND);

		final long projectId = createProject(validCreateBody("NOTE-SHARE-PJ"));
		final Cookie outsiderCookie = loginAs(outsider);
		final long outsiderNoteId = createNote(outsiderCookie, "외부 노트");
		expectError(postJson(shares(outsiderNoteId), outsiderCookie,
			body("shareType", "PROJECT", "targetId", projectId)), ErrorCode.NOTE_SHARE_TARGET_NOT_FOUND);

		postJson(shares(noteId), owner, body("shareType", "USER", "targetId", outsider.getId()))
			.andExpect(status().isCreated());
		expectError(postJson(shares(noteId), owner, body("shareType", "USER", "targetId", outsider.getId())),
			ErrorCode.NOTE_SHARE_DUPLICATED);

		deactivate(outsider);
		expectError(postJson(shares(noteId), owner, body("shareType", "USER", "targetId", outsider.getId())),
			ErrorCode.NOTE_SHARE_TARGET_NOT_FOUND);
	}

	@Test
	@DisplayName("프로젝트 공유는 읽을 때마다 멤버 여부를 확인하므로, 멤버에서 빠지면 즉시 접근이 막힌다")
	void projectShareFollowsCurrentMembership() throws Exception {
		// 게이트 승인 액터(BUSINESS_OWNER)의 마지막 보유자는 제외할 수 없으므로(GATE_APPROVER_NOT_REMOVABLE) 제외 대상은 DEVELOPER로 둔다
		final Cookie owner = loginAs(businessOwner);
		final var projectBody = validCreateBody("NOTE-PJ");
		projectBody.put("visibility", "MEMBERS_ONLY");
		final long projectId = createProject(projectBody);
		final long noteId = createNote(owner, "프로젝트 공유");

		final JsonNode share = createdResponse(postJson(shares(noteId), owner,
			body("shareType", "PROJECT", "targetId", projectId)));
		assertThat(share.get("targetName").asString()).isEqualTo("구매 발주 시스템 구축");

		final Cookie member = loginAs(developer);
		assertThat(readResponse(getAs(member, NOTES + "/{id}", noteId)).get("readOnly").asBoolean()).isTrue();
		expectError(getAs(loginAs(outsider), NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);

		deleteAs(loginAs(creator), "/api/projects/{id}/members/{userId}", projectId, developer.getId())
			.andExpect(status().isOk());

		expectError(getAs(member, NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);
		assertThat(readResponse(getAs(member, SHARED)).get("items").size()).isZero();
	}

	@Test
	@DisplayName("소유자가 비활성화되어도 공유받은 사람은 계속 읽을 수 있다")
	void ownerDeactivationKeepsSharedNoteReadable() throws Exception {
		final Cookie owner = loginAs(developer);
		final Cookie sharee = loginAs(outsider);
		final long noteId = createNote(owner, "퇴사자 노트");
		postJson(shares(noteId), owner, body("shareType", "USER", "targetId", outsider.getId()))
			.andExpect(status().isCreated());

		deactivate(developer);

		assertThat(readResponse(getAs(sharee, NOTES + "/{id}", noteId)).get("readOnly").asBoolean()).isTrue();
	}

	@Test
	@DisplayName("공유받은 사람이 비활성화되면 공유 기록이 남아 있어도 노트를 읽을 수 없다")
	void deactivatedRecipientLosesAccess() throws Exception {
		final Cookie owner = loginAs(developer);
		final Cookie sharee = loginAs(outsider);
		final long noteId = createNote(owner, "비활성 수신자");
		postJson(shares(noteId), owner, body("shareType", "USER", "targetId", outsider.getId()))
			.andExpect(status().isCreated());
		getAs(sharee, NOTES + "/{id}", noteId).andExpect(status().isOk());

		deactivate(outsider);

		expectError(getAs(sharee, NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);
	}

	@Test
	@DisplayName("노트를 삭제하면 공유 기록도 함께 지워진다")
	void deletingNoteRemovesShares() throws Exception {
		final Cookie owner = loginAs(developer);
		final long noteId = createNote(owner, "삭제 대상");
		postJson(shares(noteId), owner, body("shareType", "USER", "targetId", outsider.getId()))
			.andExpect(status().isCreated());

		deleteAs(owner, NOTES + "/{id}", noteId).andExpect(status().isNoContent());

		final Integer remaining = jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM note_shares WHERE note_id = ?", Integer.class, noteId);
		assertThat(remaining).isZero();
	}

	private long createNote(final Cookie cookie, final String title) throws Exception {
		return createdResponse(postJson(NOTES, cookie, body("requestId", newRequestId(), "title", title, "content", "본문")))
			.get("id").asLong();
	}

	private static String shares(final long noteId) {
		return NOTES + "/" + noteId + "/shares";
	}

	private static String links(final long noteId) {
		return NOTES + "/" + noteId + "/links";
	}

	/** 생성 응답(201)의 response 본문. */
	private static JsonNode createdResponse(final ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return JsonMapper.builder().build().readTree(json).get("response");
	}
}
