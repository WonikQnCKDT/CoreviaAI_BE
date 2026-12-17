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
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 폴더 이동(FR-PSN-05): 본인 폴더만, 순환 금지, 기본 폴더 이동 금지. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NoteFolderMoveApiIntegrationTest extends ProjectApiTestSupport {

	private static final String FOLDERS = "/api/me/note-folders";
	private static final String NOTES = "/api/me/notes";

	@Test
	@DisplayName("폴더를 다른 폴더 아래로 옮기면 새 부모가 바뀌고, 안에 있던 노트는 그대로 남는다")
	void movesFolderKeepingItsNotes() throws Exception {
		final Cookie cookie = loginAs(developer);
		final long parentId = createFolder(cookie, "프로젝트", null);
		final long folderId = createFolder(cookie, "설계", null);
		postJson(NOTES, cookie, body("requestId", newRequestId(), "folderId", folderId, "title", "안의 노트")).andExpect(status().isCreated());

		final JsonNode moved = readResponse(patchJson(cookie, body("parentId", parentId), FOLDERS + "/{id}/move",
			folderId));
		assertThat(moved.get("parentId").asLong()).isEqualTo(parentId);
		assertThat(readResponse(getAs(cookie, NOTES + "?folderId={f}", folderId)).get("items").size()).isEqualTo(1);
	}

	@Test
	@DisplayName("폴더를 자기 자신이나 자기 하위 폴더 아래로 옮기면 순환으로 거부된다")
	void rejectsCycles() throws Exception {
		final Cookie cookie = loginAs(developer);
		final long parentId = createFolder(cookie, "상위", null);
		final long childId = createFolder(cookie, "하위", parentId);

		expectError(patchJson(cookie, body("parentId", parentId), FOLDERS + "/{id}/move", parentId),
			ErrorCode.NOTE_FOLDER_CYCLE);
		expectError(patchJson(cookie, body("parentId", childId), FOLDERS + "/{id}/move", parentId),
			ErrorCode.NOTE_FOLDER_CYCLE);
	}

	@Test
	@DisplayName("기본 폴더(수신함)는 옮길 수 없다")
	void defaultFolderCannotMove() throws Exception {
		final Cookie cookie = loginAs(developer);
		final long inboxId = inboxId(cookie);
		final long folderId = createFolder(cookie, "다른 폴더", null);

		expectError(patchJson(cookie, body("parentId", folderId), FOLDERS + "/{id}/move", inboxId),
			ErrorCode.NOTE_FOLDER_DEFAULT_MOVE_FORBIDDEN);
	}

	@Test
	@DisplayName("다른 사용자의 폴더는 옮기거나 목적지로 쓸 수 없고, 존재를 드러내지 않는다")
	void otherUsersFoldersAreHidden() throws Exception {
		final Cookie owner = loginAs(developer);
		final Cookie other = loginAs(outsider);
		final long ownFolderId = createFolder(owner, "내 폴더", null);
		final long otherFolderId = createFolder(other, "남의 폴더", null);

		expectError(patchJson(other, body("parentId", otherFolderId), FOLDERS + "/{id}/move", ownFolderId),
			ErrorCode.NOTE_FOLDER_NOT_FOUND);
		expectError(patchJson(owner, body("parentId", otherFolderId), FOLDERS + "/{id}/move", ownFolderId),
			ErrorCode.NOTE_FOLDER_NOT_FOUND);
	}

	private long createFolder(final Cookie cookie, final String name, final Long parentId) throws Exception {
		return createdResponse(postJson(FOLDERS, cookie, body("requestId", newRequestId(), "name", name, "parentId", parentId)))
			.get("id").asLong();
	}

	private long inboxId(final Cookie cookie) throws Exception {
		for (final JsonNode folder : readResponse(getAs(cookie, FOLDERS))) {
			if (folder.get("defaultFolder").asBoolean()) {
				return folder.get("id").asLong();
			}
		}
		throw new AssertionError("수신함이 없습니다");
	}

	/** 생성 응답(201)의 response 본문. */
	private static JsonNode createdResponse(final ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return JsonMapper.builder().build().readTree(json).get("response");
	}
}
