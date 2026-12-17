package org.wonik.coreviaai_be.domain.feature.board.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BoardPostApiIntegrationTest extends ProjectApiTestSupport {

	private static final String POSTS = PROJECTS + "/{id}/posts";
	private static final String POST = POSTS + "/{postId}";
	private static final byte[] CONTENT = "자료".getBytes(StandardCharsets.UTF_8);

	private long projectId;
	private Cookie pm;
	private Cookie author;
	private Cookie otherMember;

	@BeforeEach
	void createBoardProject() throws Exception {
		projectId = boardProject("BOARD-1");
		pm = loginAs(creator);
		author = loginAs(developer);
		otherMember = loginAs(businessOwner);
	}

	@Test
	@DisplayName("고정 글이 먼저 나오고, 작성자만 고치며 PM은 지운다. 비멤버·경영진은 쓰지 못하고 이력은 남기지 않는다")
	void pinSortsFirstAndOwnPermission() throws Exception {
		final JsonNode olderPinned = createPost(author, postBody("먼저 고정", true));
		final JsonNode unpinned = createPost(author, postBody("나중 일반", false));
		final JsonNode newerPinned = createPost(author, postBody("나중 고정", true));

		final JsonNode items = readResponse(getAs(author, POSTS, projectId)).get("items");
		assertThat(items).extracting(item -> item.get("id").asLong())
			.containsExactly(newerPinned.get("id").asLong(), olderPinned.get("id").asLong(), unpinned.get("id").asLong());
		assertThat(items.get(0).get("pinned").asBoolean()).isTrue();
		assertThat(items.get(2).get("pinned").asBoolean()).isFalse();

		final JsonNode firstPage = readResponse(getAs(author, POSTS + "?size=1", projectId));
		assertThat(firstPage.get("items").get(0).get("id").asLong()).isEqualTo(newerPinned.get("id").asLong());
		assertThat(firstPage.get("hasNext").asBoolean()).isTrue();
		final JsonNode secondPage = readResponse(getAs(author,
			POSTS + "?size=1&cursor={cursor}", projectId, firstPage.get("nextCursor").asString()));
		assertThat(secondPage.get("items").get(0).get("id").asLong()).isEqualTo(olderPinned.get("id").asLong());
		final JsonNode thirdPage = readResponse(getAs(author,
			POSTS + "?size=1&cursor={cursor}", projectId, secondPage.get("nextCursor").asString()));
		assertThat(thirdPage.get("items").get(0).get("id").asLong()).isEqualTo(unpinned.get("id").asLong());
		assertThat(thirdPage.get("hasNext").asBoolean()).isFalse();

		readResponse(getAs(loginAs(outsider), POSTS, projectId));
		readResponse(getAs(loginAs(itExecutive), POSTS, projectId));
		expectError(postCreate(loginAs(outsider), postBody("비멤버", false)),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		expectError(postCreate(loginAs(itExecutive), postBody("경영진", false)),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);

		final long postId = unpinned.get("id").asLong();
		final long version = unpinned.get("version").asLong();
		final JsonNode patched = readResponse(patchJson(author, postBody("작성자 수정", false, version),
			POST, projectId, postId));
		assertThat(patched.get("title").asString()).isEqualTo("작성자 수정");
		assertThat(patched.get("authorUserId").asLong()).isEqualTo(developer.getId());
		assertThat(patched.get("version").asLong()).isEqualTo(version + 1);

		expectError(patchJson(otherMember, postBody("다른 멤버", false, patched.get("version").asLong()),
			POST, projectId, postId), ErrorCode.PROJECT_ACTION_FORBIDDEN);
		expectError(patchJson(author, postBody("낡은 수정", false, version), POST, projectId, postId),
			ErrorCode.CONCURRENT_MODIFICATION);
		assertThat(jdbcTemplate.queryForObject("select title from board_posts where id = ?", String.class, postId))
			.isEqualTo("작성자 수정");

		final int audits = auditLogRepository.findAll().size();
		deleteAs(pm, POST, projectId, postId).andExpect(status().isNoContent());
		assertThat(auditLogRepository.findAll()).hasSize(audits);
		assertThat(jdbcTemplate.queryForObject("select count(*) from task_histories", Integer.class)).isZero();
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from information_schema.tables where lower(table_name) = 'board_post_histories'",
			Integer.class)).isZero();
		assertThat(jdbcTemplate.queryForObject(
			"select deleted_at is not null from board_posts where id = ?", Boolean.class, postId)).isTrue();
		expectError(getAs(author, POST, projectId, postId), ErrorCode.BOARD_POST_NOT_FOUND);
		getAs(pm, POSTS, projectId).andExpect(jsonPath("$.response.items[?(@.id == " + postId + ")]").isEmpty());

		mockMvc.perform(put(POSTS, projectId).cookie(author)).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("같은 requestId 재전송은 최초 응답을 돌려주지만, 멤버십이 회수되면 재생도 거부한다")
	void replayIsDeniedAfterMembershipIsRevoked() throws Exception {
		final String requestId = newRequestId();
		final Map<String, Object> body = new java.util.LinkedHashMap<>(postBody("재전송", false));
		body.put("requestId", requestId);

		final JsonNode first = jsonMapper.readTree(postJson(postsUrl(), author, body).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
		final JsonNode replay = jsonMapper.readTree(postJson(postsUrl(), author, body).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
		assertThat(replay.get("id").asLong()).isEqualTo(first.get("id").asLong());

		jdbcTemplate.update("delete from project_member_actors where project_member_id in "
			+ "(select id from project_members where project_id = ? and user_id = ?)", projectId, developer.getId());
		jdbcTemplate.update("delete from project_members where project_id = ? and user_id = ?",
			projectId, developer.getId());

		expectError(postJson(postsUrl(), author, body), ErrorCode.PROJECT_ACTION_FORBIDDEN);
		assertThat(jdbcTemplate.queryForObject("select count(*) from board_posts where project_id = ?",
			Integer.class, projectId)).isEqualTo(1);
	}

	@Test
	@DisplayName("다른 프로젝트 파일은 붙일 수 없고, 같은 프로젝트의 삭제되지 않은 파일만 연결한다")
	void attachmentMustBelongToTheSameProject() throws Exception {
		final long otherProjectId = boardProject("BOARD-2");
		final long foreignFileId = upload(author, otherProjectId);

		expectError(postCreate(author, postBody("자료", false, List.of(foreignFileId))),
			ErrorCode.PROJECT_FILE_NOT_FOUND);
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from board_posts where project_id = ?", Integer.class, projectId)).isZero();

		final long fileId = upload(author, projectId);
		final JsonNode created = createPost(author, postBody("자료", true, List.of(fileId)));
		assertThat(created.get("fileIds")).extracting(node -> node.asLong()).containsExactly(fileId);
		assertThat(readResponse(getAs(author, POST, projectId, created.get("id").asLong())).get("fileIds"))
			.extracting(node -> node.asLong()).containsExactly(fileId);

		jdbcTemplate.update("update files set deleted_at = current_timestamp where id = ?", fileId);
		expectError(patchJson(author, postBody("자료", true, created.get("version").asLong(), List.of(fileId)),
			POST, projectId, created.get("id").asLong()), ErrorCode.PROJECT_FILE_NOT_FOUND);
	}

	private long boardProject(final String code) throws Exception {
		final Map<String, Object> body = validCreateBody(code);
		body.put("features", List.of("WBS", "BOARD", "FILE"));
		body.put("gateApproverActor", null);
		return createProject(body);
	}

	private ResultActions postCreate(final Cookie cookie, final Map<String, Object> body) throws Exception {
		final Map<String, Object> withRequestId = new java.util.LinkedHashMap<>(body);
		withRequestId.put("requestId", newRequestId());
		return postJson(postsUrl(), cookie, withRequestId);
	}

	private JsonNode createPost(final Cookie cookie, final Map<String, Object> body) throws Exception {
		final MvcResult result = postCreate(cookie, body).andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}

	private String postsUrl() {
		return PROJECTS + "/" + projectId + "/posts";
	}

	private static Map<String, Object> postBody(final String title, final boolean pinned) {
		return postBody(title, pinned, List.of());
	}

	private static Map<String, Object> postBody(final String title, final boolean pinned, final long version) {
		final Map<String, Object> body = postBody(title, pinned, List.of());
		body.put("version", version);
		return body;
	}

	private static Map<String, Object> postBody(
		final String title,
		final boolean pinned,
		final long version,
		final List<Long> fileIds
	) {
		final Map<String, Object> body = postBody(title, pinned, fileIds);
		body.put("version", version);
		return body;
	}

	private static Map<String, Object> postBody(final String title, final boolean pinned, final List<Long> fileIds) {
		return body("title", title, "body", "본문", "pinned", pinned, "fileIds", fileIds);
	}

	private long upload(final Cookie cookie, final long targetProjectId) throws Exception {
		final ResultActions actions = mockMvc.perform(multipart(PROJECTS + "/{id}/files", targetProjectId)
			.file(new MockMultipartFile("file", "note.txt", MediaType.TEXT_PLAIN_VALUE, CONTENT))
			.param("requestId", newRequestId())
			.cookie(cookie));
		return readResponse(actions).get("id").asLong();
	}
}
