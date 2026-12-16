package org.wonik.coreviaai_be.domain.feature.note.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;

/** FR-PSN-07 선택 텍스트를 개인 노트와 원본 링크로 저장한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SelectionNoteApiIntegrationTest extends ProjectApiTestSupport {

	@Autowired
	private NoteRepository noteRepository;

	@Autowired
	private NoteVersionRepository noteVersionRepository;

	@Autowired
	private KnowledgeHubRegistrationRepository registrationRepository;

	@Test
	void savesVisibleTaskTextIntoTheInboxAndHidesInvisibleSources() throws Exception {
		final Map<String, Object> project = validCreateBody("SEL-1");
		project.put("visibility", "MEMBERS_ONLY");
		final long projectId = createProject(project);
		final Cookie pm = loginAs(creator);
		final long taskId = readResponse(postJson("/api/projects/" + projectId + "/wbs/tasks", pm, body("requestId", UUID.randomUUID().toString(),
			"parentTaskId", null, "name", "설계", "description", null, "assigneeUserId", developer.getId(),
			"startDate", "2026-12-01", "endDate", "2026-12-10", "estimatedEffort", null)))
			.get("taskId").asLong();

		final JsonNode saved = created(postJson("/api/me/notes/selections", pm, body(
			"sourceType", "TASK", "sourceId", taskId, "projectId", projectId,
			"selectedText", "  범위에서 제외할 항목  ", "folderId", null)));
		assertThat(saved.get("noteId").asLong()).isPositive();
		assertThat(saved.get("folderId").asLong()).isPositive();
		assertThat(contentOf(saved.get("noteId").asLong()))
			.contains("범위에서 제외할 항목")
			.contains("/projects/" + projectId + "/tasks/" + taskId);
		assertThat(jdbcTemplate.queryForObject(
			"select content from notes where id = ?", String.class, saved.get("noteId").asLong()))
			.doesNotContain("범위에서 제외할 항목");
		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from note_links where note_id = ? and target_type = 'TASK' and target_id = ?",
			Integer.class, saved.get("noteId").asLong(), taskId)).isEqualTo(1);

		expectError(postJson("/api/me/notes/selections", loginAs(salesExecutive), body(
			"sourceType", "TASK", "sourceId", taskId, "projectId", projectId, "selectedText", "숨김")),
			ErrorCode.PROJECT_NOT_FOUND);
		expectError(postJson("/api/me/notes/selections", pm, body(
			"sourceType", "BOARD_POST", "sourceId", 1, "projectId", projectId, "selectedText", "게시글")),
			ErrorCode.FEATURE_DISABLED);
	}

	@Test
	void copiesReadableCompanyDocumentsAsEditableNotesWithSourceSnapshot() throws Exception {
		final long sourceId = noteRepository.save(Note.company(creator.getId(), "보안 가이드", "# 접근 권한\n\n내용을 확인합니다.")).getId();
		final NoteVersion initial = noteVersionRepository.save(
			NoteVersion.of(sourceId, 1, "보안 가이드", "# 접근 권한\n\n내용을 확인합니다."));
		final Cookie user = loginAs(developer);
		final JsonNode saved = created(postJson("/api/me/notes/selections", user, body(
			"sourceType", "KNOWLEDGE", "sourceId", sourceId, "wholeDocument", true,
			"sourceVersionId", initial.getId(), "selectedText", null, "folderId", null)));
		final long noteId = saved.get("noteId").asLong();
		assertThat(contentOf(noteId))
			.isEqualTo("# 접근 권한\n\n내용을 확인합니다.");
		assertThat(jdbcTemplate.queryForObject("select source_title from note_links where note_id = ?", String.class, noteId))
			.isEqualTo("보안 가이드");
		assertThat(jdbcTemplate.queryForObject("select source_version_id from note_links where note_id = ?", Long.class, noteId))
			.isEqualTo(initial.getId());

		noteVersionRepository.save(NoteVersion.of(sourceId, 2, "개정 보안 가이드", "# 새 접근 권한"));
		expectError(postJson("/api/me/notes/selections", user, body(
			"sourceType", "KNOWLEDGE", "sourceId", sourceId, "sourceVersionId", initial.getId(), "wholeDocument", true)),
			ErrorCode.NOTE_NOT_FOUND);
		assertThat(jdbcTemplate.queryForObject("select source_version_no from note_links where note_id = ?", Integer.class, noteId))
			.isEqualTo(1);
		final long newCopyId = created(postJson("/api/me/notes/selections", user, body(
			"sourceType", "KNOWLEDGE", "sourceId", sourceId, "wholeDocument", true))).get("noteId").asLong();
		assertThat(contentOf(newCopyId))
			.isEqualTo("# 새 접근 권한");
		assertThat(jdbcTemplate.queryForObject("select source_version_no from note_links where note_id = ?", Integer.class, newCopyId))
			.isEqualTo(2);

		expectError(postJson("/api/me/notes/selections", user, body(
			"sourceType", "KNOWLEDGE", "sourceId", Long.MAX_VALUE, "wholeDocument", true,
			"selectedText", null, "folderId", null)), ErrorCode.NOTE_NOT_FOUND);
	}

	@Test
	void copiesOnlyTheCurrentlyApprovedKnowledgeVersionAndKeepsItsAttribution() throws Exception {
		final Note source = noteRepository.save(Note.of(creator.getId(), null, "작성 중 제목", "초안"));
		final NoteVersion approved = noteVersionRepository.save(NoteVersion.of(source.getId(), 3, "승인 문서", "# 승인된 본문"));
		final KnowledgeHubRegistration registration = registrationRepository.save(
			KnowledgeHubRegistration.request(source.getId(), creator.getId()));
		registration.approve(approved.getId(), creator.getId(), Instant.now());
		registrationRepository.save(registration);

		final Cookie user = loginAs(developer);
		final JsonNode saved = created(postJson("/api/me/notes/selections", user, body(
			"sourceType", "KNOWLEDGE", "sourceId", source.getId(), "sourceVersionId", approved.getId(),
			"wholeDocument", true, "folderId", null)));
		final long noteId = saved.get("noteId").asLong();
		assertThat(contentOf(noteId))
			.isEqualTo("# 승인된 본문");
		assertThat(jdbcTemplate.queryForObject("select source_title from note_links where note_id = ?", String.class, noteId))
			.isEqualTo("승인 문서");
		assertThat(jdbcTemplate.queryForObject("select source_version_no from note_links where note_id = ?", Integer.class, noteId))
			.isEqualTo(3);

		expectError(postJson("/api/me/notes/selections", user, body(
			"sourceType", "KNOWLEDGE", "sourceId", source.getId(), "sourceVersionId", Long.MAX_VALUE,
			"wholeDocument", true, "folderId", null)), ErrorCode.NOTE_NOT_FOUND);
	}

	private JsonNode created(final ResultActions actions) throws Exception {
		final MvcResult result = actions.andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}

	/** 노트 본문은 저장할 때 암호화되므로, 복호화된 값은 엔티티로 읽는다. */
	private String contentOf(final long noteId) {
		return noteRepository.findById(noteId).orElseThrow().getContent();
	}
}
