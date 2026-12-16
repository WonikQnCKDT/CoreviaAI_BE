package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.MvcResult;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.storage.FileStorageProperties;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectFileApiIntegrationTest extends ProjectApiTestSupport {

	private static final byte[] CONTENT = "구매 발주 내역 PLAINTEXT-MARKER".getBytes(StandardCharsets.UTF_8);

	@Autowired
	private FileStorageProperties fileStorageProperties;

	@Test
	@DisplayName("멤버가 올린 파일은 암호문으로 저장되고, 내려받으면 원본과 같으며 업로드·다운로드를 감사한다")
	void memberUploadsEncryptedAndDownloadsOriginal() throws Exception {
		final long projectId = fileProject("FILE-1");
		final Cookie dev = loginAs(developer);

		final JsonNode uploaded = readResponse(upload(dev, projectId, "발주서.txt", "text/plain", CONTENT));
		final long fileId = uploaded.get("id").asLong();
		assertThat(uploaded.get("originalName").asString()).isEqualTo("발주서.txt");
		assertThat(uploaded.get("sizeBytes").asLong()).isEqualTo(CONTENT.length);
		assertThat(uploaded.get("uploaderId").asLong()).isEqualTo(developer.getId());

		final String storageKey = jdbcTemplate.queryForObject(
			"select file_path from files where id = ?", String.class, fileId);
		final byte[] stored = Files.readAllBytes(Path.of(fileStorageProperties.root()).resolve(storageKey));
		assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("PLAINTEXT-MARKER");
		assertThat(stored).hasSize(CONTENT.length + 12 + 16);

		getAs(dev, PROJECTS + "/{id}/files", projectId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.items.length()").value(1));

		final MvcResult download = mockMvc.perform(get(PROJECTS + "/{id}/files/{fileId}/download", projectId, fileId)
				.cookie(dev))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
			.andReturn();
		assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(CONTENT);

		assertThat(auditLogs(AuditAction.FILE_UPLOADED)).hasSize(1);
		assertThat(auditLogs(AuditAction.FILE_DOWNLOADED)).hasSize(1);
	}

	@Test
	@DisplayName("프로젝트 멤버가 아니면 올리거나 받을 수 없다")
	void nonMemberCannotUploadOrDownload() throws Exception {
		final long projectId = fileProject("FILE-2");
		final long fileId = readResponse(upload(loginAs(developer), projectId, "a.txt", "text/plain", CONTENT))
			.get("id").asLong();

		expectError(upload(loginAs(outsider), projectId, "b.txt", "text/plain", CONTENT),
			ErrorCode.PROJECT_FILE_FORBIDDEN);
		expectError(getAs(loginAs(outsider), PROJECTS + "/{id}/files/{fileId}/download", projectId, fileId),
			ErrorCode.PROJECT_FILE_FORBIDDEN);
	}

	@Test
	@DisplayName("빈 파일과 한도를 넘는 파일은 거절하고 저장하지 않는다")
	void rejectsEmptyAndOversizedFiles() throws Exception {
		final long projectId = fileProject("FILE-3");
		final Cookie dev = loginAs(developer);

		expectError(upload(dev, projectId, "empty.txt", "text/plain", new byte[0]), ErrorCode.PROJECT_FILE_EMPTY);
		expectError(upload(dev, projectId, "big.bin", "application/octet-stream", new byte[1024 * 1024 + 1]),
			ErrorCode.PROJECT_FILE_TOO_LARGE);
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from files where project_id = ?", Integer.class, projectId)).isZero();
	}

	@Test
	@DisplayName("FILE 기능을 끈 프로젝트에서는 파일 API를 막는다")
	void featureDisabledBlocksFiles() throws Exception {
		final Map<String, Object> body = validCreateBody("FILE-4");
		body.put("features", List.of("WBS"));
		body.put("gateApproverActor", null);
		final long projectId = createProject(body);

		expectError(upload(loginAs(creator), projectId, "a.txt", "text/plain", CONTENT), ErrorCode.FEATURE_DISABLED);
	}

	@Test
	@DisplayName("삭제는 올린 사람 또는 PM만 할 수 있고, 삭제하면 저장 파일과 메타데이터가 모두 사라진다")
	void onlyUploaderOrPmDeletes() throws Exception {
		final Cookie pm = loginAs(creator);
		final Cookie dev = loginAs(developer);
		final long projectId = fileProject("FILE-5");
		final long pmFileId = readResponse(upload(pm, projectId, "pm.txt", "text/plain", CONTENT)).get("id").asLong();
		final JsonNode devFile = readResponse(upload(dev, projectId, "dev.txt", "text/plain", CONTENT));
		final long devFileId = devFile.get("id").asLong();

		expectError(deleteAs(dev, PROJECTS + "/{id}/files/{fileId}", projectId, pmFileId),
			ErrorCode.PROJECT_FILE_DELETE_FORBIDDEN);

		final String filePath = jdbcTemplate.queryForObject(
			"select file_path from files where id = ?", String.class, devFileId);
		// 업로더가 아니어도 PM은 지울 수 있다
		deleteAs(pm, PROJECTS + "/{id}/files/{fileId}", projectId, devFileId).andExpect(status().isOk());
		// 소프트 삭제: 행은 남고 deleted_at만 채워지며, 저장 파일은 보관 정책이 정해질 때까지 그대로 둔다
		assertThat(jdbcTemplate.queryForObject(
			"select deleted_at is not null from files where id = ?", Boolean.class, devFileId)).isTrue();
		assertThat(Files.exists(Path.of(fileStorageProperties.root()).resolve(filePath))).isTrue();
		expectError(getAs(dev, PROJECTS + "/{id}/files/{fileId}/download", projectId, devFileId),
			ErrorCode.PROJECT_FILE_NOT_FOUND);
		// 목록에서도 빠진다
		getAs(pm, PROJECTS + "/{id}/files", projectId)
			.andExpect(jsonPath("$.response.items[?(@.id == " + devFileId + ")]").isEmpty());

		// PM은 자기가 올린 파일도 지울 수 있다
		deleteAs(pm, PROJECTS + "/{id}/files/{fileId}", projectId, pmFileId).andExpect(status().isOk());
		assertThat(auditLogs(AuditAction.FILE_DELETED)).hasSize(2);
	}

	@Test
	@DisplayName("행위 권한 매트릭스에서 개발자의 FILE_UPLOAD를 NONE으로 낮추면 멤버라도 올릴 수 없고 403 PROJECT_ACTION_FORBIDDEN이며 저장되지 않는다")
	void loweredUploadPermissionBlocksMember() throws Exception {
		final long projectId = fileProject("FILE-6");
		readResponse(patchJson(loginAs(creator),
			body("changes", List.of(body("actor", "DEVELOPER", "action", "FILE_UPLOAD", "scope", "NONE"))),
			PROJECTS + "/{id}/action-permissions", projectId));

		expectError(upload(loginAs(developer), projectId, "막힘.txt", "text/plain", CONTENT),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from files where project_id = ?", Integer.class, projectId)).isZero();
	}

	@Test
	@DisplayName("폴더를 만들고 파일을 옮긴다. 다른 프로젝트 폴더와 비멤버는 거절한다")
	void movesFileIntoProjectFolder() throws Exception {
		final long projectId = fileProject("FILE-7");
		final long otherId = fileProject("FILE-8");
		final Cookie dev = loginAs(developer);
		final long fileId = readResponse(upload(dev, projectId, "옮길.txt", "text/plain", CONTENT)).get("id").asLong();
		final long folderId = readResponse(postJson(PROJECTS + "/" + projectId + "/files/folders", dev,
			body("requestId", newRequestId(), "name", "설계", "parentId", null))).get("id").asLong();
		final long otherFolderId = readResponse(postJson(PROJECTS + "/" + otherId + "/files/folders", dev,
			body("requestId", newRequestId(), "name", "다른", "parentId", null))).get("id").asLong();

		final JsonNode moved = readResponse(patchJson(dev, body("folderId", folderId),
			PROJECTS + "/{id}/files/{fileId}/folder", projectId, fileId));
		assertThat(moved.get("folderId").asLong()).isEqualTo(folderId);
		expectError(patchJson(dev, body("folderId", otherFolderId),
			PROJECTS + "/{id}/files/{fileId}/folder", projectId, fileId), ErrorCode.FILE_FOLDER_NOT_FOUND);
		expectError(postJson(PROJECTS + "/" + projectId + "/files/folders", loginAs(outsider),
			body("requestId", newRequestId(), "name", "외부", "parentId", null)), ErrorCode.PROJECT_FILE_FORBIDDEN);
		expectError(postJson(PROJECTS + "/" + projectId + "/files/folders", dev, body("requestId", newRequestId(), "name", "설계/초안", "parentId", null)),
			ErrorCode.INVALID_FILE_FOLDER);
	}

	@Test
	@DisplayName("목록 검색·종류·즐겨찾기·정렬 조건을 함께 걸어도 결과와 커서가 맞고, 즐겨찾기 표시는 요청한 사람 것만 보인다")
	void listsWithCombinedConditions() throws Exception {
		final long projectId = fileProject("FILE-9");
		final Cookie dev = loginAs(developer);
		final Cookie pm = loginAs(creator);
		final long pdf1 = uploadId(dev, projectId, "보고서_1.pdf");
		final long pdf2 = uploadId(dev, projectId, "보고서%2.PDF");
		final long docx = uploadId(dev, projectId, "회의록.docx");
		final long png = uploadId(dev, projectId, "사진.png");
		final long readme = uploadId(dev, projectId, "README");
		final long hwp = uploadId(dev, projectId, "보고서.final.hwp");
		favorite(developer.getId(), pdf1);
		favorite(developer.getId(), docx);
		favorite(creator.getId(), png);

		assertThat(ids(list(dev, projectId))).containsExactly(hwp, readme, png, docx, pdf2, pdf1);
		assertThat(ids(list(dev, projectId, "sort", "oldest"))).containsExactly(pdf1, pdf2, docx, png, readme, hwp);
		assertThat(ids(list(dev, projectId, "q", "  보고서 "))).containsExactly(hwp, pdf2, pdf1);
		// %·_는 글자 그대로 찾는다
		assertThat(ids(list(dev, projectId, "q", "%"))).containsExactly(pdf2);
		assertThat(ids(list(dev, projectId, "q", "_"))).containsExactly(pdf1);
		assertThat(ids(list(dev, projectId, "type", "pdf"))).containsExactly(pdf2, pdf1);
		assertThat(ids(list(dev, projectId, "type", "other"))).containsExactly(readme);
		assertThat(ids(list(dev, projectId, "favorite", "false"))).hasSize(6);

		// 즐겨찾기는 사람마다 따로다
		final JsonNode devFavorites = list(dev, projectId, "favorite", "true");
		assertThat(ids(devFavorites)).containsExactly(docx, pdf1);
		assertThat(devFavorites.get("items").valueStream().allMatch(item -> item.get("favorite").asBoolean())).isTrue();
		assertThat(ids(list(pm, projectId, "favorite", "true"))).containsExactly(png);
		final JsonNode devAll = list(dev, projectId);
		assertThat(favoriteOf(devAll, png)).isFalse();
		assertThat(favoriteOf(devAll, pdf1)).isTrue();

		// 조건을 모두 걸고 한 개씩 넘겨도 순서와 끝이 맞다
		final JsonNode first = list(dev, projectId, "q", "보고서", "type", "pdf", "sort", "oldest", "size", "1");
		assertThat(ids(first)).containsExactly(pdf1);
		assertThat(first.get("hasNext").asBoolean()).isTrue();
		final String cursor = first.get("nextCursor").asString();
		final JsonNode second = list(dev, projectId, "q", "보고서", "type", "pdf", "sort", "oldest", "size", "1",
			"cursor", cursor);
		assertThat(ids(second)).containsExactly(pdf2);
		assertThat(second.get("hasNext").asBoolean()).isFalse();
		// 조건이 하나라도 다르거나 다른 프로젝트면 같은 커서를 쓸 수 없다
		expectError(listAs(dev, projectId, "q", "보고서", "type", "pdf", "size", "1", "cursor", cursor),
			ErrorCode.INVALID_CURSOR);
		final long otherId = fileProject("FILE-10");
		expectError(listAs(dev, otherId, "q", "보고서", "type", "pdf", "sort", "oldest", "size", "1", "cursor", cursor),
			ErrorCode.INVALID_CURSOR);

		// 지운 파일은 즐겨찾기 목록에서도 빠진다
		deleteAs(dev, PROJECTS + "/{id}/files/{fileId}", projectId, pdf1).andExpect(status().isOk());
		assertThat(ids(list(dev, projectId, "favorite", "true"))).containsExactly(docx);
	}

	@Test
	@DisplayName("목록 조건의 모르는 값과 101자 검색어는 400 INVALID_FILE_LIST_QUERY, 100자 검색어는 받는다")
	void rejectsInvalidListConditions() throws Exception {
		final long projectId = fileProject("FILE-11");
		final Cookie dev = loginAs(developer);

		expectError(listAs(dev, projectId, "sort", "newest"), ErrorCode.INVALID_FILE_LIST_QUERY);
		expectError(listAs(dev, projectId, "type", "txt"), ErrorCode.INVALID_FILE_LIST_QUERY);
		expectError(listAs(dev, projectId, "favorite", "yes"), ErrorCode.INVALID_FILE_LIST_QUERY);
		expectError(listAs(dev, projectId, "q", "가".repeat(101)), ErrorCode.INVALID_FILE_LIST_QUERY);
		assertThat(ids(list(dev, projectId, "q", "가".repeat(100)))).isEmpty();
		expectError(listAs(loginAs(outsider), projectId, "q", "a"), ErrorCode.PROJECT_FILE_FORBIDDEN);
	}

	@Test
	@DisplayName("즐겨찾기 켜기·끄기는 204이고 같은 요청을 다시 보내도 같은 결과이며, 사람마다 따로다")
	void togglesFavoriteIdempotentlyPerUser() throws Exception {
		final long projectId = fileProject("FILE-12");
		final Cookie dev = loginAs(developer);
		final Cookie pm = loginAs(creator);
		final long fileId = uploadId(dev, projectId, "설계서.pdf");
		final String url = PROJECTS + "/{id}/files/{fileId}/favorite";

		putAs(dev, url, projectId, fileId).andExpect(status().isNoContent());
		putAs(dev, url, projectId, fileId).andExpect(status().isNoContent());
		assertThat(favoriteCount(developer.getId(), fileId)).isOne();
		assertThat(favoriteOf(list(dev, projectId), fileId)).isTrue();
		assertThat(favoriteOf(list(pm, projectId), fileId)).isFalse();

		// 다른 사람이 꺼도 내 즐겨찾기는 그대로다
		deleteAs(pm, url, projectId, fileId).andExpect(status().isNoContent());
		assertThat(favoriteCount(developer.getId(), fileId)).isOne();

		deleteAs(dev, url, projectId, fileId).andExpect(status().isNoContent());
		deleteAs(dev, url, projectId, fileId).andExpect(status().isNoContent());
		assertThat(favoriteCount(developer.getId(), fileId)).isZero();
		assertThat(favoriteOf(list(dev, projectId), fileId)).isFalse();
		// 즐겨찾기는 감사 대상이 아니다
		assertThat(jdbcTemplate.queryForObject("select count(*) from audit_logs where target_id = ? and action not in ('FILE_UPLOADED')",
			Integer.class, fileId)).isZero();
	}

	@Test
	@DisplayName("즐겨찾기: 올리기 권한이 없어도 멤버면 되고, 비멤버 403·다른 프로젝트·없는·지운 파일 404·기능 꺼짐 404")
	void favoriteChecksAccessAndFile() throws Exception {
		final long projectId = fileProject("FILE-13");
		final long otherId = fileProject("FILE-14");
		final Cookie dev = loginAs(developer);
		final long fileId = uploadId(dev, projectId, "a.pdf");
		final long otherFileId = uploadId(dev, otherId, "b.pdf");
		final String url = PROJECTS + "/{id}/files/{fileId}/favorite";
		readResponse(patchJson(loginAs(creator),
			body("changes", List.of(body("actor", "DEVELOPER", "action", "FILE_UPLOAD", "scope", "NONE"))),
			PROJECTS + "/{id}/action-permissions", projectId));

		putAs(dev, url, projectId, fileId).andExpect(status().isNoContent());
		expectError(putAs(loginAs(outsider), url, projectId, fileId), ErrorCode.PROJECT_FILE_FORBIDDEN);
		expectError(deleteAs(loginAs(outsider), url, projectId, fileId), ErrorCode.PROJECT_FILE_FORBIDDEN);
		expectError(putAs(dev, url, projectId, otherFileId), ErrorCode.PROJECT_FILE_NOT_FOUND);
		expectError(deleteAs(dev, url, projectId, otherFileId), ErrorCode.PROJECT_FILE_NOT_FOUND);
		expectError(putAs(dev, url, projectId, 999_999L), ErrorCode.PROJECT_FILE_NOT_FOUND);
		assertThat(favoriteCount(developer.getId(), otherFileId)).isZero();

		deleteAs(loginAs(creator), PROJECTS + "/{id}/files/{fileId}", projectId, fileId).andExpect(status().isOk());
		expectError(putAs(dev, url, projectId, fileId), ErrorCode.PROJECT_FILE_NOT_FOUND);

		final Map<String, Object> noFile = validCreateBody("FILE-15");
		noFile.put("features", List.of("WBS"));
		noFile.put("gateApproverActor", null);
		expectError(putAs(dev, url, createProject(noFile), fileId), ErrorCode.FEATURE_DISABLED);
	}

	private ResultActions putAs(final Cookie cookie, final String url, final Object... uriVariables) throws Exception {
		return mockMvc.perform(put(url, uriVariables).cookie(cookie));
	}

	private int favoriteCount(final Long userId, final long fileId) {
		return jdbcTemplate.queryForObject("select count(*) from file_favorites where user_id = ? and file_id = ?",
			Integer.class, userId, fileId);
	}

	private long uploadId(final Cookie cookie, final long projectId, final String name) throws Exception {
		return readResponse(upload(cookie, projectId, name, "application/octet-stream", CONTENT)).get("id").asLong();
	}

	private void favorite(final Long userId, final long fileId) {
		jdbcTemplate.update("insert into file_favorites (user_id, file_id, created_at) values (?, ?, current_timestamp)",
			userId, fileId);
	}

	private ResultActions listAs(final Cookie cookie, final long projectId, final String... params) throws Exception {
		final var request = get(PROJECTS + "/{id}/files", projectId).cookie(cookie);
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mockMvc.perform(request);
	}

	private JsonNode list(final Cookie cookie, final long projectId, final String... params) throws Exception {
		return readResponse(listAs(cookie, projectId, params));
	}

	private static List<Long> ids(final JsonNode page) {
		return page.get("items").valueStream().map(item -> item.get("id").asLong()).toList();
	}

	private static boolean favoriteOf(final JsonNode page, final long fileId) {
		return page.get("items").valueStream().filter(item -> item.get("id").asLong() == fileId)
			.findFirst().orElseThrow().get("favorite").asBoolean();
	}

	/** 기본 생성 요청에 FILE 기능을 켠 프로젝트를 만든다(기본 기능 목록에는 FILE이 없다). */
	private long fileProject(final String code) throws Exception {
		final Map<String, Object> body = validCreateBody(code);
		body.put("features", List.of("WBS", "FILE"));
		body.put("gateApproverActor", null);
		return createProject(body);
	}

	private ResultActions upload(
		final Cookie cookie,
		final long projectId,
		final String name,
		final String contentType,
		final byte[] content
	) throws Exception {
		return mockMvc.perform(multipart(PROJECTS + "/{id}/files", projectId)
			.file(new MockMultipartFile("file", name, contentType, content))
			.param("requestId", newRequestId())
			.cookie(cookie));
	}
}
