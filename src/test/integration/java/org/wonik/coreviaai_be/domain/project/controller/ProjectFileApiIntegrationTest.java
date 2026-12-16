package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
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
