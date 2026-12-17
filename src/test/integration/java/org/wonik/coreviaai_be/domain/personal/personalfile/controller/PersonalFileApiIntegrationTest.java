package org.wonik.coreviaai_be.domain.personal.personalfile.controller;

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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditLog;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.storage.FileStorageProperties;
import org.wonik.global.user.entity.User;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * 개인 파일 API(SCRUM-206, Confluence 06-4). 본인만 다루고 남의 것은 404, 시스템 관리자도 쓸 수 있다.
 * 파일 메뉴 프로젝트 목록(/api/me/file-projects)은 {@link FileMenuProjectApiIntegrationTest}에서 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PersonalFileApiIntegrationTest extends ProjectApiTestSupport {

	private static final String FILES = "/api/me/files";
	private static final String FOLDERS = FILES + "/folders";
	private static final String COPIES = FILES + "/copies";
	private static final byte[] CONTENT = "개인 메모 PLAINTEXT-MARKER".getBytes(StandardCharsets.UTF_8);

	@Autowired
	private FileStorageProperties fileStorageProperties;

	@Test
	@DisplayName("올린 개인 파일은 암호문으로 저장되고 201로 응답하며, 내려받으면 원본과 같고 업로드·다운로드를 개인 파일로 감사한다")
	void uploadsEncryptedAndDownloadsOriginal() throws Exception {
		final Cookie dev = loginAs(developer);

		final JsonNode uploaded = created(upload(dev, "C:\\내 문서\\메모.txt", "text/plain; charset=utf-8", CONTENT, null));
		final long fileId = uploaded.get("id").asLong();
		assertThat(uploaded.get("originalName").asString()).isEqualTo("메모.txt");
		assertThat(uploaded.get("contentType").asString()).isEqualTo("text/plain");
		assertThat(uploaded.get("sizeBytes").asLong()).isEqualTo(CONTENT.length);
		assertThat(uploaded.get("folderId").isNull()).isTrue();
		assertThat(uploaded.get("createdAt").asString()).isNotBlank();

		final String storageKey = jdbcTemplate.queryForObject(
			"select file_path from user_files where id = ?", String.class, fileId);
		final byte[] stored = Files.readAllBytes(Path.of(fileStorageProperties.root()).resolve(storageKey));
		assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("PLAINTEXT-MARKER");
		assertThat(jdbcTemplate.queryForObject("select count(*) from files", Integer.class)).isZero();

		final MvcResult download = mockMvc.perform(get(FILES + "/{fileId}/download", fileId).cookie(dev))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/plain"))
			.andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, CONTENT.length))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"))
			.andReturn();
		assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(CONTENT);

		final List<AuditLog> uploads = auditLogs(AuditAction.FILE_UPLOADED);
		assertThat(uploads).singleElement().satisfies(log -> {
			assertThat(log.getTargetType()).isEqualTo(AuditTargetType.PERSONAL_FILE);
			assertThat(log.getTargetId()).isEqualTo(fileId);
			assertThat(log.getActorUserId()).isEqualTo(developer.getId());
			assertThat(log.getDetails()).doesNotContain("메모.txt");
		});
		assertThat(auditLogs(AuditAction.FILE_DOWNLOADED)).singleElement()
			.satisfies(log -> assertThat(log.getTargetType()).isEqualTo(AuditTargetType.PERSONAL_FILE));
	}

	@Test
	@DisplayName("남의 개인 파일은 목록에 없고, 받기·삭제·이동은 없는 파일과 같은 404이며 파일은 그대로 남는다")
	void otherUsersFileIsInvisible() throws Exception {
		final Cookie dev = loginAs(developer);
		final Cookie other = loginAs(outsider);
		final long fileId = created(upload(dev, "내것.txt", "text/plain", CONTENT, null)).get("id").asLong();
		final long otherFolderId = created(postJson(FOLDERS, other, body("name", "남의 폴더"))).get("id").asLong();

		assertThat(readResponse(getAs(other, FILES)).get("items").size()).isZero();
		expectError(getAs(other, FILES + "/{id}/download", fileId), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		expectError(deleteAs(other, FILES + "/{id}", fileId), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		expectError(patchJson(other, body("folderId", otherFolderId), FILES + "/{id}/folder", fileId),
			ErrorCode.PERSONAL_FILE_NOT_FOUND);
		expectError(getAs(dev, FILES + "/{id}/download", Long.MAX_VALUE), ErrorCode.PERSONAL_FILE_NOT_FOUND);

		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from user_files where id = ? and deleted_at is null and folder_id is null",
			Integer.class, fileId)).isOne();
		assertThat(auditLogs(AuditAction.FILE_DOWNLOADED)).isEmpty();
		assertThat(auditLogs(AuditAction.FILE_DELETED)).isEmpty();
	}

	@Test
	@DisplayName("남의 폴더나 없는 폴더로는 올리거나 옮길 수 없고 404 PERSONAL_FILE_FOLDER_NOT_FOUND이며 저장되지 않는다")
	void otherUsersFolderIsRejected() throws Exception {
		final Cookie dev = loginAs(developer);
		final long othersFolder = created(postJson(FOLDERS, loginAs(outsider), body("name", "남의 폴더"))).get("id").asLong();
		final long fileId = created(upload(dev, "a.txt", "text/plain", CONTENT, null)).get("id").asLong();

		expectError(upload(dev, "b.txt", "text/plain", CONTENT, othersFolder), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(upload(dev, "b.txt", "text/plain", CONTENT, Long.MAX_VALUE), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(patchJson(dev, body("folderId", othersFolder), FILES + "/{id}/folder", fileId),
			ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(postJson(FOLDERS, dev, body("name", "하위", "parentId", othersFolder)),
			ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);

		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from user_files where owner_user_id = ?", Integer.class, developer.getId())).isOne();
		assertThat(readResponse(getAs(dev, FOLDERS)).size()).isZero();
	}

	@Test
	@DisplayName("빈 파일은 400, 최대 크기를 1바이트라도 넘으면 413이며 메타데이터를 남기지 않는다. 최대 크기와 같으면 올라간다")
	void rejectsEmptyAndTooLarge() throws Exception {
		final Cookie dev = loginAs(developer);
		final int max = (int)fileStorageProperties.maxSizeBytes();

		expectError(upload(dev, "empty.txt", "text/plain", new byte[0], null), ErrorCode.PERSONAL_FILE_EMPTY);
		expectError(upload(dev, "big.bin", "application/octet-stream", new byte[max + 1], null),
			ErrorCode.PERSONAL_FILE_TOO_LARGE);
		assertThat(jdbcTemplate.queryForObject("select count(*) from user_files", Integer.class)).isZero();
		assertThat(auditLogs(AuditAction.FILE_UPLOADED)).isEmpty();

		final JsonNode exact = created(upload(dev, "exact.bin", null, new byte[max], null));
		assertThat(exact.get("sizeBytes").asLong()).isEqualTo(max);
		assertThat(exact.get("contentType").asString()).isEqualTo("application/octet-stream");
	}

	@Test
	@DisplayName("file 파트가 없거나 경로 ID·folderId가 0 이하면 400이다")
	void rejectsMalformedRequests() throws Exception {
		final Cookie dev = loginAs(developer);

		mockMvc.perform(multipart(FILES).cookie(dev)).andExpect(status().isBadRequest());
		mockMvc.perform(multipart(FILES).file(file("a.txt", "text/plain", CONTENT)).param("folderId", "0").cookie(dev))
			.andExpect(status().isBadRequest());
		getAs(dev, FILES + "/{id}/download", 0).andExpect(status().isBadRequest());
		deleteAs(dev, FILES + "/{id}", -1).andExpect(status().isBadRequest());
		assertThat(jdbcTemplate.queryForObject("select count(*) from user_files", Integer.class)).isZero();
	}

	@Test
	@DisplayName("삭제는 소프트 삭제다. 목록·받기에서 빠지고 다시 지우면 404이며 감사 로그는 한 번만 남는다")
	void softDeletesOwnFile() throws Exception {
		final Cookie dev = loginAs(developer);
		final long keep = created(upload(dev, "keep.txt", "text/plain", CONTENT, null)).get("id").asLong();
		final long gone = created(upload(dev, "gone.txt", "text/plain", CONTENT, null)).get("id").asLong();

		deleteAs(dev, FILES + "/{id}", gone)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));

		final JsonNode items = readResponse(getAs(dev, FILES)).get("items");
		assertThat(items.size()).isOne();
		assertThat(items.get(0).get("id").asLong()).isEqualTo(keep);
		expectError(getAs(dev, FILES + "/{id}/download", gone), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		expectError(deleteAs(dev, FILES + "/{id}", gone), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from user_files where id = ? and deleted_at is not null", Integer.class, gone)).isOne();
		assertThat(auditLogs(AuditAction.FILE_DELETED)).singleElement().satisfies(log -> {
			assertThat(log.getTargetType()).isEqualTo(AuditTargetType.PERSONAL_FILE);
			assertThat(log.getTargetId()).isEqualTo(gone);
		});
	}

	@Test
	@DisplayName("목록은 본인 파일을 id 내림차순 커서로 준다. size 경계(1·100)는 통과, 0·101·잘못된 커서는 400")
	void pagesOwnFilesByCursor() throws Exception {
		final Cookie dev = loginAs(developer);
		final long first = created(upload(dev, "1.txt", "text/plain", CONTENT, null)).get("id").asLong();
		final long second = created(upload(dev, "2.txt", "text/plain", CONTENT, null)).get("id").asLong();
		final long third = created(upload(dev, "3.txt", "text/plain", CONTENT, null)).get("id").asLong();
		created(upload(loginAs(outsider), "남.txt", "text/plain", CONTENT, null));

		final JsonNode page1 = readResponse(getAs(dev, FILES + "?size=2"));
		assertThat(ids(page1)).containsExactly(third, second);
		assertThat(page1.get("hasNext").asBoolean()).isTrue();
		final JsonNode page2 = readResponse(getAs(dev, FILES + "?size=2&cursor=" + page1.get("nextCursor").asString()));
		assertThat(ids(page2)).containsExactly(first);
		assertThat(page2.get("hasNext").asBoolean()).isFalse();
		assertThat(page2.get("nextCursor").isNull()).isTrue();

		assertThat(ids(readResponse(getAs(dev, FILES + "?size=1")))).containsExactly(third);
		assertThat(ids(readResponse(getAs(dev, FILES + "?size=100")))).containsExactly(third, second, first);
		getAs(dev, FILES + "?size=0").andExpect(status().isBadRequest());
		getAs(dev, FILES + "?size=101").andExpect(status().isBadRequest());
		expectError(getAs(dev, FILES + "?cursor=not-a-cursor"), ErrorCode.INVALID_CURSOR);
	}

	@Test
	@DisplayName("목록 검색·종류·즐겨찾기·정렬 조건을 함께 걸어도 결과와 커서가 맞고, 본인 즐겨찾기만 보이며 남의 파일은 섞이지 않는다")
	void listsWithCombinedConditions() throws Exception {
		final Cookie dev = loginAs(developer);
		final long pdf = createdId(dev, "Plan_A.pdf");
		final long xlsx = createdId(dev, "plan_b.XLSX");
		final long zip = createdId(dev, "백업.tar.gz");
		final long noExt = createdId(dev, "plan.");
		final long othersPdf = createdId(loginAs(outsider), "Plan_C.pdf");
		jdbcTemplate.update("insert into user_file_favorites (user_id, file_id, created_at) values (?, ?, current_timestamp)",
			developer.getId(), xlsx);
		jdbcTemplate.update("insert into user_file_favorites (user_id, file_id, created_at) values (?, ?, current_timestamp)",
			outsider.getId(), othersPdf);

		assertThat(ids(list(dev, "q", "PLAN"))).containsExactly(noExt, xlsx, pdf);
		assertThat(ids(list(dev, "q", "_a"))).containsExactly(pdf);
		assertThat(ids(list(dev, "type", "pdf"))).containsExactly(pdf);
		assertThat(ids(list(dev, "type", "archive"))).containsExactly(zip);
		assertThat(ids(list(dev, "type", "other"))).containsExactly(noExt);
		final JsonNode favorites = list(dev, "favorite", "true");
		assertThat(ids(favorites)).containsExactly(xlsx);
		assertThat(favorites.get("items").get(0).get("favorite").asBoolean()).isTrue();
		assertThat(list(dev).get("items").get(0).get("favorite").asBoolean()).isFalse();

		final JsonNode first = list(dev, "q", "plan", "sort", "oldest", "size", "2");
		assertThat(ids(first)).containsExactly(pdf, xlsx);
		final JsonNode second = list(dev, "q", "plan", "sort", "oldest", "size", "2",
			"cursor", first.get("nextCursor").asString());
		assertThat(ids(second)).containsExactly(noExt);
		assertThat(second.get("hasNext").asBoolean()).isFalse();
		expectError(listAs(dev, "q", "plan", "size", "2", "cursor", first.get("nextCursor").asString()),
			ErrorCode.INVALID_CURSOR);
		// 다른 사람의 커서는 범위(소유자)가 달라 쓸 수 없다
		expectError(listAs(loginAs(outsider), "q", "plan", "sort", "oldest", "size", "2",
			"cursor", first.get("nextCursor").asString()), ErrorCode.INVALID_CURSOR);

		expectError(listAs(dev, "sort", "OLDEST"), ErrorCode.INVALID_FILE_LIST_QUERY);
		expectError(listAs(dev, "type", "image2"), ErrorCode.INVALID_FILE_LIST_QUERY);
		expectError(listAs(dev, "favorite", "1"), ErrorCode.INVALID_FILE_LIST_QUERY);
		expectError(listAs(dev, "q", "a".repeat(101)), ErrorCode.INVALID_FILE_LIST_QUERY);

		// 지운 파일은 즐겨찾기 목록에서도 빠진다
		deleteAs(dev, FILES + "/{id}", xlsx).andExpect(status().isOk());
		assertThat(ids(list(dev, "favorite", "true"))).isEmpty();
	}

	@Test
	@DisplayName("개인 파일 즐겨찾기 켜기·끄기는 204·멱등이고, 남의·없는·지운 파일은 404이며 감사하지 않는다")
	void togglesOwnFavoriteOnly() throws Exception {
		final Cookie dev = loginAs(developer);
		final Cookie other = loginAs(outsider);
		final long fileId = createdId(dev, "메모.txt");
		final String url = FILES + "/{id}/favorite";

		putAs(dev, url, fileId).andExpect(status().isNoContent());
		putAs(dev, url, fileId).andExpect(status().isNoContent());
		assertThat(favoriteCount(fileId)).isOne();
		assertThat(list(dev).get("items").get(0).get("favorite").asBoolean()).isTrue();

		expectError(putAs(other, url, fileId), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		expectError(deleteAs(other, url, fileId), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		expectError(putAs(dev, url, Long.MAX_VALUE), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		assertThat(favoriteCount(fileId)).isOne();

		deleteAs(dev, url, fileId).andExpect(status().isNoContent());
		deleteAs(dev, url, fileId).andExpect(status().isNoContent());
		assertThat(favoriteCount(fileId)).isZero();
		assertThat(list(dev).get("items").get(0).get("favorite").asBoolean()).isFalse();

		deleteAs(dev, FILES + "/{id}", fileId).andExpect(status().isOk());
		expectError(putAs(dev, url, fileId), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		putAs(null, url, fileId).andExpect(status().isUnauthorized());
		mockMvc.perform(put(FILES + "/{id}/favorite", 0).cookie(dev)).andExpect(status().isBadRequest());
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from audit_logs where target_id = ? and action not in ('FILE_UPLOADED', 'FILE_DELETED')",
			Integer.class, fileId)).isZero();
	}

	@Test
	@DisplayName("개인 폴더 이름 바꾸기: 200·공백 제거·재전송 같은 결과, 이름 규칙 400, 남의·없는 폴더 404")
	void renamesOwnFolder() throws Exception {
		final Cookie dev = loginAs(developer);
		final long folderId = created(postJson(FOLDERS, dev, body("name", "메모"))).get("id").asLong();
		final long othersFolder = created(postJson(FOLDERS, loginAs(outsider), body("name", "남의 폴더"))).get("id").asLong();
		final String url = FOLDERS + "/{id}";

		final JsonNode renamed = readResponse(patchJson(dev, body("name", "  메모 v2 "), url, folderId));
		assertThat(renamed.get("name").asString()).isEqualTo("메모 v2");
		assertThat(renamed.get("id").asLong()).isEqualTo(folderId);
		readResponse(patchJson(dev, body("name", "메모 v2"), url, folderId));

		expectError(patchJson(dev, body("name", "a".repeat(101)), url, folderId), ErrorCode.INVALID_FILE_FOLDER);
		expectError(patchJson(dev, body("name", "a\\b"), url, folderId), ErrorCode.INVALID_FILE_FOLDER);
		expectError(patchJson(dev, body("name", "x"), url, othersFolder), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(patchJson(dev, body("name", "a/b"), url, othersFolder), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(patchJson(dev, body("name", "x"), url, Long.MAX_VALUE), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		assertThat(jdbcTemplate.queryForObject("select name from user_file_folders where id = ?", String.class,
			othersFolder)).isEqualTo("남의 폴더");
	}

	@Test
	@DisplayName("개인 폴더 삭제: 204, 안의 파일(지운 파일 포함)은 폴더 없음, 하위 폴더는 상위로, 이름 없이 감사. 남의 폴더·재삭제 404")
	void deletesOwnFolder() throws Exception {
		final Cookie dev = loginAs(developer);
		final Cookie other = loginAs(outsider);
		final long top = created(postJson(FOLDERS, dev, body("name", "상위"))).get("id").asLong();
		final long target = created(postJson(FOLDERS, dev, body("name", "비밀 폴더", "parentId", top))).get("id").asLong();
		final long child = created(postJson(FOLDERS, dev, body("name", "하위", "parentId", target))).get("id").asLong();
		final long kept = created(upload(dev, "a.txt", "text/plain", CONTENT, target)).get("id").asLong();
		final long removed = created(upload(dev, "b.txt", "text/plain", CONTENT, target)).get("id").asLong();
		deleteAs(dev, FILES + "/{id}", removed).andExpect(status().isOk());
		final long othersFolder = created(postJson(FOLDERS, other, body("name", "남의 폴더"))).get("id").asLong();
		final String url = FOLDERS + "/{id}";

		expectError(deleteAs(other, url, target), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(deleteAs(dev, url, othersFolder), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		deleteAs(dev, url, target).andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from user_files where id in (?, ?) and folder_id is null", Integer.class, kept, removed))
			.isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("select parent_id from user_file_folders where id = ?", Long.class, child))
			.isEqualTo(top);
		assertThat(readResponse(getAs(dev, FOLDERS)).size()).isEqualTo(2);
		final List<AuditLog> logs = auditLogs(AuditAction.FILE_FOLDER_DELETED);
		assertThat(logs).hasSize(1);
		assertThat(logs.get(0).getTargetType()).isEqualTo(AuditTargetType.PERSONAL_FILE_FOLDER);
		assertThat(logs.get(0).getTargetId()).isEqualTo(target);
		assertThat(logs.get(0).getDetails()).contains("movedFileCount").doesNotContain("비밀 폴더");

		expectError(deleteAs(dev, url, target), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(patchJson(dev, body("folderId", target), FILES + "/{id}/folder", kept),
			ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(upload(dev, "c.txt", "text/plain", CONTENT, target), ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		deleteAs(null, url, top).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("프로젝트 파일을 내 폴더로 복사하면 201·favorite=false, 새 키로 다시 암호화하고 이름 없이 감사한다. 재전송은 같은 응답, 다른 본문 409")
	void copiesProjectFileToOwnFiles() throws Exception {
		final Cookie dev = loginAs(developer);
		final long projectId = fileProject("PFILE-1");
		final long sourceFile = projectUpload(dev, projectId, "계약서.pdf");
		final long folderId = created(postJson(FOLDERS, dev, body("name", "받은 파일"))).get("id").asLong();
		final String requestId = newRequestId();
		final Map<String, Object> body = copyBody(requestId, "PROJECT", projectId, sourceFile, folderId);

		final JsonNode copied = created(postJson(COPIES, dev, body));
		final long copyId = copied.get("id").asLong();
		assertThat(copied.get("originalName").asString()).isEqualTo("계약서.pdf");
		assertThat(copied.get("sizeBytes").asLong()).isEqualTo(CONTENT.length);
		assertThat(copied.get("folderId").asLong()).isEqualTo(folderId);
		assertThat(copied.get("favorite").asBoolean()).isFalse();
		final String copyKey = jdbcTemplate.queryForObject("select file_path from user_files where id = ?", String.class, copyId);
		final String sourceKey = jdbcTemplate.queryForObject("select file_path from files where id = ?", String.class, sourceFile);
		assertThat(copyKey).isNotEqualTo(sourceKey);
		final MvcResult download = mockMvc.perform(get(FILES + "/{id}/download", copyId).cookie(dev))
			.andExpect(status().isOk()).andReturn();
		assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(CONTENT);

		final List<AuditLog> logs = auditLogs(AuditAction.FILE_COPIED);
		assertThat(logs).hasSize(1);
		assertThat(logs.get(0).getTargetType()).isEqualTo(AuditTargetType.PERSONAL_FILE);
		assertThat(logs.get(0).getTargetId()).isEqualTo(copyId);
		assertThat(logs.get(0).getDetails()).contains(String.valueOf(sourceFile)).doesNotContain("계약서");

		assertThat(created(postJson(COPIES, dev, body)).get("id").asLong()).isEqualTo(copyId);
		assertThat(jdbcTemplate.queryForObject("select count(*) from user_files where owner_user_id = ?", Integer.class,
			developer.getId())).isOne();
		expectError(postJson(COPIES, dev, copyBody(requestId, "PROJECT", projectId, sourceFile, null)),
			ErrorCode.REQUEST_ID_CONFLICT);
	}

	@Test
	@DisplayName("내 파일로 복사 판정: 본문 400(개인 원본 포함) → 남의 폴더 404 → 원본 비멤버 403·파일 404 → 크기 413. 시스템 관리자는 404, 미로그인 401")
	void copyToOwnFilesRejects() throws Exception {
		final Cookie dev = loginAs(developer);
		final long projectId = fileProject("PFILE-2");
		final long sourceFile = projectUpload(dev, projectId, "원본.txt");
		final long ownFile = createdId(dev, "내 파일.txt");
		final long othersFolder = created(postJson(FOLDERS, loginAs(outsider), body("name", "남의 폴더"))).get("id").asLong();

		expectError(postJson(COPIES, dev, copyBody(newRequestId(), "PERSONAL", null, ownFile, null)),
			ErrorCode.INVALID_FILE_COPY_REQUEST);
		expectError(postJson(COPIES, dev, copyBody(newRequestId(), "PROJECT", projectId, -1L, null)),
			ErrorCode.INVALID_FILE_COPY_REQUEST);
		expectError(postJson(COPIES, dev, body("source", body("space", "PROJECT", "projectId", projectId, "fileId", sourceFile))),
			ErrorCode.INVALID_FILE_COPY_REQUEST);
		expectError(postJson(COPIES, dev, copyBody(newRequestId(), "PROJECT", projectId, sourceFile, othersFolder)),
			ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND);
		expectError(postJson(COPIES, loginAs(outsider), copyBody(newRequestId(), "PROJECT", projectId, sourceFile, null)),
			ErrorCode.PROJECT_FILE_FORBIDDEN);
		expectError(postJson(COPIES, dev, copyBody(newRequestId(), "PROJECT", projectId, Long.MAX_VALUE, null)),
			ErrorCode.PROJECT_FILE_NOT_FOUND);
		final User admin = saveUser("sysadmin02", USER_PASSWORD, SystemRole.SYSTEM_ADMIN, null);
		expectError(postJson(COPIES, loginAs(admin), copyBody(newRequestId(), "PROJECT", projectId, sourceFile, null)),
			ErrorCode.PROJECT_NOT_FOUND);
		jdbcTemplate.update("update files set size_bytes = ? where id = ?", fileStorageProperties.maxSizeBytes() + 1, sourceFile);
		expectError(postJson(COPIES, dev, copyBody(newRequestId(), "PROJECT", projectId, sourceFile, null)),
			ErrorCode.PERSONAL_FILE_TOO_LARGE);
		postJson(COPIES, null, copyBody(newRequestId(), "PROJECT", projectId, sourceFile, null))
			.andExpect(status().isUnauthorized());

		assertThat(jdbcTemplate.queryForObject("select count(*) from user_files", Integer.class)).isOne();
		assertThat(auditLogs(AuditAction.FILE_COPIED)).isEmpty();
	}

	private static Map<String, Object> copyBody(final String requestId, final String space, final Long projectId,
		final Long fileId, final Long folderId) {
		return body("requestId", requestId, "source", body("space", space, "projectId", projectId, "fileId", fileId),
			"folderId", folderId);
	}

	private long fileProject(final String code) throws Exception {
		final Map<String, Object> body = validCreateBody(code);
		body.put("features", List.of("WBS", "FILE"));
		body.put("gateApproverActor", null);
		return createProject(body);
	}

	private long projectUpload(final Cookie cookie, final long projectId, final String name) throws Exception {
		return readResponse(mockMvc.perform(multipart(PROJECTS + "/{id}/files", projectId)
				.file(file(name, "application/octet-stream", CONTENT))
				.param("requestId", newRequestId())
				.cookie(cookie)))
			.get("id").asLong();
	}

	private ResultActions putAs(final Cookie cookie, final String url, final Object... uriVariables) throws Exception {
		final var request = put(url, uriVariables);
		return mockMvc.perform(cookie == null ? request : request.cookie(cookie));
	}

	private int favoriteCount(final long fileId) {
		return jdbcTemplate.queryForObject("select count(*) from user_file_favorites where file_id = ?",
			Integer.class, fileId);
	}

	private long createdId(final Cookie cookie, final String name) throws Exception {
		return created(upload(cookie, name, "application/octet-stream", CONTENT, null)).get("id").asLong();
	}

	private ResultActions listAs(final Cookie cookie, final String... params) throws Exception {
		final var request = get(FILES).cookie(cookie);
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mockMvc.perform(request);
	}

	private JsonNode list(final Cookie cookie, final String... params) throws Exception {
		return readResponse(listAs(cookie, params));
	}

	@Test
	@DisplayName("폴더를 만들고 파일을 넣고 빼며, 폴더 목록은 본인 것만 준다. 이름 규칙은 프로젝트 폴더와 같다")
	void managesOwnFolders() throws Exception {
		final Cookie dev = loginAs(developer);
		final JsonNode folder = created(postJson(FOLDERS, dev, body("name", "  설계  ")));
		final long folderId = folder.get("id").asLong();
		assertThat(folder.get("name").asString()).isEqualTo("설계");
		assertThat(folder.get("parentId").isNull()).isTrue();
		final long childId = created(postJson(FOLDERS, dev, body("name", "a".repeat(100), "parentId", folderId)))
			.get("id").asLong();
		created(postJson(FOLDERS, loginAs(outsider), body("name", "남의 폴더")));

		final JsonNode folders = readResponse(getAs(dev, FOLDERS));
		assertThat(folders.size()).isEqualTo(2);
		assertThat(folders.get(1).get("id").asLong()).isEqualTo(childId);
		assertThat(folders.get(1).get("parentId").asLong()).isEqualTo(folderId);

		final JsonNode inFolder = created(upload(dev, "a.txt", "text/plain", CONTENT, folderId));
		assertThat(inFolder.get("folderId").asLong()).isEqualTo(folderId);
		final long fileId = inFolder.get("id").asLong();

		final JsonNode moved = readResponse(patchJson(dev, body("folderId", childId), FILES + "/{id}/folder", fileId));
		assertThat(moved.get("folderId").asLong()).isEqualTo(childId);
		final Map<String, Object> outOfFolder = body("folderId", null);
		final JsonNode out = readResponse(patchJson(dev, outOfFolder, FILES + "/{id}/folder", fileId));
		assertThat(out.get("folderId").isNull()).isTrue();

		expectError(postJson(FOLDERS, dev, body("name", "설계/초안")), ErrorCode.INVALID_FILE_FOLDER);
		expectError(postJson(FOLDERS, dev, body("name", "설계\\초안")), ErrorCode.INVALID_FILE_FOLDER);
		expectError(postJson(FOLDERS, dev, body("name", "a".repeat(101))), ErrorCode.INVALID_FILE_FOLDER);
		postJson(FOLDERS, dev, body("name", "   ")).andExpect(status().isBadRequest());
		postJson(FOLDERS, dev, body("name", "x", "parentId", 0)).andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("시스템 관리자도 본인 개인 파일을 올리고 받고 지운다. 남의 개인 파일은 관리자도 404다")
	void systemAdminUsesOwnPersonalFiles() throws Exception {
		final User admin = saveUser("sysadmin01", USER_PASSWORD, SystemRole.SYSTEM_ADMIN, null);
		final Cookie adminCookie = loginAs(admin);
		final long devFile = created(upload(loginAs(developer), "dev.txt", "text/plain", CONTENT, null)).get("id").asLong();

		final long adminFile = created(upload(adminCookie, "admin.txt", "text/plain", CONTENT, null)).get("id").asLong();
		final long adminFolder = created(postJson(FOLDERS, adminCookie, body("name", "관리"))).get("id").asLong();
		readResponse(patchJson(adminCookie, body("folderId", adminFolder), FILES + "/{id}/folder", adminFile));
		assertThat(ids(readResponse(getAs(adminCookie, FILES)))).containsExactly(adminFile);
		mockMvc.perform(get(FILES + "/{id}/download", adminFile).cookie(adminCookie)).andExpect(status().isOk());

		expectError(getAs(adminCookie, FILES + "/{id}/download", devFile), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		expectError(deleteAs(adminCookie, FILES + "/{id}", devFile), ErrorCode.PERSONAL_FILE_NOT_FOUND);
		deleteAs(adminCookie, FILES + "/{id}", adminFile).andExpect(status().isOk());
	}

	@Test
	@DisplayName("로그인하지 않으면 개인 파일 API는 401이다")
	void requiresLogin() throws Exception {
		getAs(null, FILES).andExpect(status().isUnauthorized());
		getAs(null, FOLDERS).andExpect(status().isUnauthorized());
		mockMvc.perform(multipart(FILES).file(file("a.txt", "text/plain", CONTENT))).andExpect(status().isUnauthorized());
	}

	private static List<Long> ids(final JsonNode page) {
		return page.get("items").valueStream().map(item -> item.get("id").asLong()).toList();
	}

	private JsonNode created(final ResultActions actions) throws Exception {
		final MvcResult result = actions.andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}

	private static MockMultipartFile file(final String name, final String contentType, final byte[] content) {
		return new MockMultipartFile("file", name, contentType, content);
	}

	private ResultActions upload(
		final Cookie cookie,
		final String name,
		final String contentType,
		final byte[] content,
		final Long folderId
	) throws Exception {
		final MockMultipartHttpServletRequestBuilder request = multipart(FILES).file(file(name, contentType, content));
		if (folderId != null) {
			request.param("folderId", String.valueOf(folderId));
		}
		return mockMvc.perform(request.cookie(cookie));
	}
}
