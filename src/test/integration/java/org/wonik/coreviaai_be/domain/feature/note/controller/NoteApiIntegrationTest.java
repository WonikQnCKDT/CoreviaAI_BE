package org.wonik.coreviaai_be.domain.feature.note.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.personal.schedule.entity.PersonalEvent;
import org.wonik.coreviaai_be.domain.personal.schedule.repository.PersonalEventRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NoteApiIntegrationTest extends ProjectApiTestSupport {

	private static final String FOLDERS = "/api/me/note-folders";
	private static final String NOTES = "/api/me/notes";
	private static final String PROJECT_NOTE_FOLDERS = "/api/projects/{id}/note-folders";
	private static final String PROJECT_NOTES = "/api/projects/{id}/project-notes";

	@Autowired
	private PersonalEventRepository personalEventRepository;

	@Autowired
	private NoteFolderRepository noteFolderRepository;

	@Autowired
	private org.springframework.jdbc.core.JdbcTemplate folderJdbc;

	@Autowired
	private org.springframework.transaction.PlatformTransactionManager folderTransactionManager;

	@Test
	@DisplayName("V105는 기존 프로젝트에서 누락된 진행보고서만 추가하고 재실행해도 기존 폴더를 보존한다")
	void backfillMissingProgressFolderOnly() throws Exception {
		final Map<String, Object> body = new HashMap<>(validCreateBody("NOTE-V105"));
		body.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "NOTE"));
		final long projectId = createProject(body);
		final String migration = new org.springframework.core.io.ClassPathResource(
			"db/migration/V105__progress_report_project_folder.sql").getContentAsString(StandardCharsets.UTF_8);
		new org.springframework.transaction.support.TransactionTemplate(folderTransactionManager).executeWithoutResult(tx -> {
			tx.setRollbackOnly();
			final String children = "SELECT id, parent_id, name, sort_order, is_default FROM note_folders "
				+ "WHERE project_id = ? AND parent_id IS NOT NULL ORDER BY sort_order, id";
			final String progress = " WHERE project_id = ? AND parent_id IS NOT NULL AND name = '진행보고서'";
			final var original = folderJdbc.queryForList(children, projectId);
			assertThat(original).hasSize(4);
			folderJdbc.execute(migration);
			assertThat(folderJdbc.queryForList(children, projectId)).isEqualTo(original);

			assertThat(folderJdbc.update("UPDATE note_folders SET name = '진행 보고서'" + progress, projectId)).isOne();
			final var spaced = folderJdbc.queryForList(children, projectId);
			folderJdbc.execute(migration);
			assertThat(folderJdbc.queryForList(children, projectId)).isEqualTo(spaced);

			assertThat(folderJdbc.update("UPDATE note_folders SET name = '사용자 자료' WHERE project_id = ? "
				+ "AND parent_id IS NOT NULL AND name = '진행 보고서'", projectId)).isOne();
			final var remaining = folderJdbc.queryForList(children, projectId);
			assertThat(remaining).hasSize(4);
			folderJdbc.execute(migration);
			final var restored = folderJdbc.queryForList(children, projectId);
			assertThat(restored).hasSize(5);
			assertThat(restored.subList(0, 4)).isEqualTo(remaining);
			assertThat(restored.get(4).get("name")).isEqualTo("진행보고서");
			assertThat(restored.get(4).get("parent_id")).isEqualTo(original.get(3).get("parent_id"));
			assertThat(folderJdbc.queryForObject("SELECT COUNT(*) FROM note_folders" + progress
				+ " AND is_default = TRUE", Long.class, projectId)).isEqualTo(1L);
			folderJdbc.execute(migration);
			assertThat(folderJdbc.queryForList(children, projectId)).isEqualTo(restored);
		});
	}

	@Test
	@DisplayName("노트 기능이 켜진 프로젝트는 기본 폴더를 만들고, 프로젝트 노트는 개인 목록과 분리한다")
	void projectNotesUseProjectFoldersAndStayOutOfPersonalList() throws Exception {
		final Map<String, Object> createBody = new HashMap<>(validCreateBody("NOTE-1"));
		createBody.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "NOTE"));
		final long projectId = createProject(createBody);
		final Cookie developerCookie = loginAs(developer);

		assertThat(noteFolderRepository.findAllByProjectIdOrderBySortOrderAscIdAsc(projectId))
			.filteredOn(folder -> folder.getParentId() != null)
			.extracting(NoteFolder::getName)
			.containsExactly("업무일지", "회의록", "주간보고서", "진행보고서");
		JsonNode folders = readResponse(getAs(developerCookie, PROJECT_NOTE_FOLDERS, projectId));
		assertThat(folders).hasSize(5);
		final List<NoteFolder> existingFolders = noteFolderRepository.findAllByProjectIdOrderBySortOrderAscIdAsc(projectId);
		existingFolders.stream().filter(folder -> folder.getParentId() != null).forEach(noteFolderRepository::delete);
		existingFolders.stream().filter(folder -> folder.getParentId() == null).forEach(noteFolderRepository::delete);
		folders = readResponse(getAs(developerCookie, PROJECT_NOTE_FOLDERS, projectId));
		assertThat(folders).hasSize(5);
		final long worklogFolderId = folders.valueStream()
			.filter(folder -> "업무일지".equals(folder.get("name").asString()))
			.findFirst().orElseThrow().get("id").asLong();
		assertThat(folders.valueStream().map(folder -> folder.get("name").asString()).toList())
			.contains("구매 발주 시스템 구축", "업무일지", "회의록", "주간보고서", "진행보고서");
		final JsonNode again = readResponse(getAs(developerCookie, PROJECT_NOTE_FOLDERS, projectId));
		assertThat(again.valueStream().filter(item -> "진행보고서".equals(item.get("name").asString())).count()).isEqualTo(1L);

		final JsonNode created = createdResponse(postJson("/api/projects/" + projectId + "/project-notes", developerCookie,
			body("requestId", newRequestId(), "folderId", worklogFolderId, "title", "프로젝트 업무일지", "content", "- 공유 내용")));
		final long noteId = created.asLong();
		final JsonNode projectNotes = readResponse(getAs(developerCookie, PROJECT_NOTES, projectId));
		final JsonNode savedProjectNote = projectNotes.valueStream()
			.filter(note -> note.get("id").asLong() == noteId).findFirst().orElseThrow();
		assertThat(savedProjectNote.get("folderId").asLong()).isEqualTo(worklogFolderId);
		assertThat(readResponse(getAs(developerCookie, NOTES)).get("items").valueStream()
			.map(note -> note.get("id").asLong()).toList()).doesNotContain(noteId);
		// 기존 GET /api/projects/{id}/notes는 노트 ID 호환 응답을 유지한다.
		assertThat(readResponse(getAs(developerCookie, "/api/projects/{id}/notes", projectId))
			.valueStream().map(JsonNode::asLong).toList()).contains(noteId);
	}

	@Test
	@DisplayName("프로젝트 노트 폴더 이름을 바꾸고, 루트·내용 있는 폴더 삭제를 막으며 빈 하위 폴더만 삭제한다")
	void projectNoteFolderRenameAndDeleteGuards() throws Exception {
		final Map<String, Object> createBody = new HashMap<>(validCreateBody("NOTE-FOLDER-CRUD"));
		createBody.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "NOTE"));
		final long projectId = createProject(createBody);
		final Cookie pmCookie = loginAs(creator);
		final JsonNode folders = readResponse(getAs(pmCookie, PROJECT_NOTE_FOLDERS, projectId));
		final long rootId = folders.valueStream().filter(folder -> folder.get("parentId").isNull())
			.findFirst().orElseThrow().get("id").asLong();
		final long meetingFolderId = folders.valueStream()
			.filter(folder -> "회의록".equals(folder.get("name").asString()))
			.findFirst().orElseThrow().get("id").asLong();
		final long emptyFolderId = folders.valueStream()
			.filter(folder -> "주간보고서".equals(folder.get("name").asString()))
			.findFirst().orElseThrow().get("id").asLong();

		final JsonNode renamed = readResponse(patchJson(pmCookie, body("name", "프로젝트 회의록"),
			PROJECT_NOTE_FOLDERS + "/{folderId}", projectId, meetingFolderId));
		assertThat(renamed.get("name").asString()).isEqualTo("프로젝트 회의록");
		assertThat(auditLogs(AuditAction.PROJECT_NOTE_FOLDER_RENAMED)).hasSize(1);
		expectError(patchJson(loginAs(outsider), body("name", "권한 없는 변경"),
			PROJECT_NOTE_FOLDERS + "/{folderId}", projectId, meetingFolderId), ErrorCode.PROJECT_ACTION_FORBIDDEN);

		postJson("/api/projects/" + projectId + "/project-notes", pmCookie,
			body("requestId", newRequestId(), "folderId", meetingFolderId, "title", "폴더 안 노트", "content", "본문"))
			.andExpect(status().isCreated());
		expectError(deleteAs(pmCookie, PROJECT_NOTE_FOLDERS + "/{folderId}", projectId, rootId),
			ErrorCode.PROJECT_NOTE_ROOT_FOLDER_DELETE_FORBIDDEN);
		expectError(deleteAs(pmCookie, PROJECT_NOTE_FOLDERS + "/{folderId}", projectId, meetingFolderId),
			ErrorCode.NOTE_FOLDER_NOT_EMPTY);

		deleteAs(pmCookie, PROJECT_NOTE_FOLDERS + "/{folderId}", projectId, emptyFolderId)
			.andExpect(status().isNoContent());
		expectError(patchJson(pmCookie, body("name", "다른 프로젝트 폴더"),
			PROJECT_NOTE_FOLDERS + "/{folderId}", projectId, emptyFolderId), ErrorCode.NOTE_FOLDER_NOT_FOUND);
		assertThat(auditLogs(AuditAction.PROJECT_NOTE_FOLDER_DELETED)).hasSize(1);
	}

	@Test
	@DisplayName("노트는 수신함에 만들어지고, 폴더 간 이동·수정·Markdown 내보내기가 된다")
	void notesCrudMoveAndExport() throws Exception {
		final Cookie cookie = loginAs(developer);
		final long inboxId = inboxId(cookie);

		final JsonNode created = createdResponse(postJson(NOTES, cookie, body("requestId", newRequestId(), "title", "  회의 메모  ", "content", "# 결정")));
		final long noteId = created.get("id").asLong();
		assertThat(created.get("folderId").asLong()).isEqualTo(inboxId);
		assertThat(created.get("title").asString()).isEqualTo("회의 메모");

		final long designId = createdResponse(postJson(FOLDERS, cookie, body("requestId", newRequestId(), "name", "설계"))).get("id").asLong();
		final JsonNode moved = readResponse(patchJson(cookie, body("title", "설계 회의", "content", "- 항목 1",
			"folderId", designId), NOTES + "/{id}", noteId));
		assertThat(moved.get("folderId").asLong()).isEqualTo(designId);
		assertThat(moved.get("title").asString()).isEqualTo("설계 회의");

		assertThat(readResponse(getAs(cookie, NOTES)).get("items").size()).isGreaterThanOrEqualTo(1);
		assertThat(readResponse(getAs(cookie, NOTES + "?folderId={f}", designId)).get("items").size()).isEqualTo(1);
		assertThat(readResponse(getAs(cookie, NOTES + "?folderId={f}", inboxId)).get("items").size()).isZero();

		final var exported = getAs(cookie, NOTES + "/{id}/export", noteId).andExpect(status().isOk()).andReturn();
		assertThat(exported.getResponse().getHeader("Content-Disposition")).contains("attachment");
		assertThat(exported.getResponse().getContentAsString(StandardCharsets.UTF_8))
			.isEqualTo("# 설계 회의\n\n- 항목 1\n");

		deleteAs(cookie, NOTES + "/{id}", noteId).andExpect(status().isNoContent());
		expectError(getAs(cookie, NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);
	}

	@Test
	@DisplayName("기본 폴더는 삭제할 수 없고, 내용이 있는 폴더도 삭제할 수 없다. 빈 폴더는 삭제된다")
	void folderDeleteGuards() throws Exception {
		final Cookie cookie = loginAs(developer);
		final long inboxId = inboxId(cookie);
		expectError(deleteAs(cookie, FOLDERS + "/{id}", inboxId), ErrorCode.NOTE_FOLDER_DEFAULT_DELETE_FORBIDDEN);

		final long folderId = createdResponse(postJson(FOLDERS, cookie, body("requestId", newRequestId(), "name", "임시"))).get("id").asLong();
		postJson(NOTES, cookie, body("requestId", newRequestId(), "folderId", folderId, "title", "내용")).andExpect(status().isCreated());
		expectError(deleteAs(cookie, FOLDERS + "/{id}", folderId), ErrorCode.NOTE_FOLDER_NOT_EMPTY);

		final long emptyId = createdResponse(postJson(FOLDERS, cookie, body("requestId", newRequestId(), "name", "빈 폴더"))).get("id").asLong();
		deleteAs(cookie, FOLDERS + "/{id}", emptyId).andExpect(status().isNoContent());
	}

	@Test
	@DisplayName("다른 사용자의 노트와 폴더는 존재를 드러내지 않고 404로 응답한다")
	void otherUsersNotesAreHidden() throws Exception {
		final Cookie owner = loginAs(developer);
		final long noteId = createdResponse(postJson(NOTES, owner, body("requestId", newRequestId(), "title", "비밀"))).get("id").asLong();
		final long folderId = createdResponse(postJson(FOLDERS, owner, body("requestId", newRequestId(), "name", "개인"))).get("id").asLong();
		final Cookie other = loginAs(outsider);

		expectError(getAs(other, NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);
		expectError(patchJson(other, body("title", "변경"), NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);
		expectError(deleteAs(other, NOTES + "/{id}", noteId), ErrorCode.NOTE_NOT_FOUND);
		expectError(getAs(other, NOTES + "/{id}/export", noteId), ErrorCode.NOTE_NOT_FOUND);
		expectError(getAs(other, NOTES + "?folderId={f}", folderId), ErrorCode.NOTE_FOLDER_NOT_FOUND);
		expectError(postJson(NOTES, other, body("requestId", newRequestId(), "folderId", folderId, "title", "침입")), ErrorCode.NOTE_FOLDER_NOT_FOUND);
	}

	@Test
	@DisplayName("제목이 비어 있으면 노트를 만들 수 없다")
	void blankTitleIsRejected() throws Exception {
		final Cookie cookie = loginAs(developer);
		postJson(NOTES, cookie, body("requestId", newRequestId(), "title", "   ")).andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("노트는 본인 일정만 연결할 수 있고, 중복 연결과 다른 사람 항목 연결은 거부된다")
	void linksOnlyToOwnEvents() throws Exception {
		final Cookie owner = loginAs(developer);
		final Cookie other = loginAs(outsider);
		final long noteId = createdResponse(postJson(NOTES, owner, body("requestId", newRequestId(), "title", "회의 준비"))).get("id").asLong();
		final long otherNoteId = createdResponse(postJson(NOTES, other, body("requestId", newRequestId(), "title", "남의 노트"))).get("id").asLong();
		final long eventId = personalEventRepository.save(PersonalEvent.create(developer.getId(), "스프린트 리뷰",
			Instant.parse("2026-12-10T01:00:00Z"), Instant.parse("2026-12-10T02:00:00Z"), false, null)).getId();

		final String links = NOTES + "/" + noteId + "/links";
		final JsonNode link = createdResponse(postJson(links, owner,
			body("targetType", "PERSONAL_EVENT", "targetId", eventId)));
		assertThat(link.get("targetType").asString()).isEqualTo("PERSONAL_EVENT");
		assertThat(link.get("targetId").asLong()).isEqualTo(eventId);
		assertThat(readResponse(getAs(owner, links)).size()).isEqualTo(1);

		expectError(postJson(links, owner, body("targetType", "PERSONAL_EVENT", "targetId", eventId)),
			ErrorCode.NOTE_LINK_DUPLICATED);
		expectError(postJson(NOTES + "/" + otherNoteId + "/links", other,
			body("targetType", "PERSONAL_EVENT", "targetId", eventId)), ErrorCode.NOTE_LINK_TARGET_NOT_FOUND);
		expectError(postJson(links, owner, body("targetType", "PERSONAL_EVENT", "targetId", 999_999_999L)),
			ErrorCode.NOTE_LINK_TARGET_NOT_FOUND);
		expectError(postJson(links, owner, body("targetType", "TASK", "targetId", 999_999_999L)),
			ErrorCode.NOTE_LINK_TARGET_NOT_FOUND);

		final long linkId = link.get("id").asLong();
		deleteAs(owner, links + "/{id}", linkId).andExpect(status().isNoContent());
		assertThat(readResponse(getAs(owner, links)).size()).isZero();
		expectError(deleteAs(owner, links + "/{id}", linkId), ErrorCode.NOTE_LINK_NOT_FOUND);

		postJson(links, owner, body("targetType", "PERSONAL_EVENT", "targetId", eventId))
			.andExpect(status().isCreated());
		deleteAs(owner, NOTES + "/{id}", noteId).andExpect(status().isNoContent());
	}

	/** 생성 응답(201)의 response 본문. readResponse는 200만 받으므로 따로 읽는다. */
	private static JsonNode createdResponse(final ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return JsonMapper.builder().build().readTree(json).get("response");
	}

	private long inboxId(final Cookie cookie) throws Exception {
		final JsonNode folders = readResponse(getAs(cookie, FOLDERS));
		for (final JsonNode folder : folders) {
			if (folder.get("defaultFolder").asBoolean()) {
				return folder.get("id").asLong();
			}
		}
		throw new AssertionError("수신함이 없습니다");
	}
}
