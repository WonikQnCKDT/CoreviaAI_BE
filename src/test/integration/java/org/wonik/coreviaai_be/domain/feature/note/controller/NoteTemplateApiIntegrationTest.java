package org.wonik.coreviaai_be.domain.feature.note.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NoteTemplateApiIntegrationTest extends ProjectApiTestSupport {

	private static final String TEMPLATES = "/api/me/note-templates";
	private static final String ADMIN_TEMPLATES = "/api/admin/note-templates";
	private static final String NOTES = "/api/me/notes";

	@Test
	@DisplayName("개인 템플릿은 소유자만 보고 고칠 수 있으며, 템플릿으로 만든 노트는 이후 템플릿 변경의 영향을 받지 않는다")
	void personalTemplateLifecycleAndCopyIsolation() throws Exception {
		final Cookie cookie = loginAs(developer);
		final JsonNode created = createdResponse(postJson(TEMPLATES, cookie,
			body("requestId", newRequestId(), "scope", "PERSONAL", "kind", "CUSTOM", "name", "  일일 보고  ", "content", "# {{title}} ({{date}})")));
		final long templateId = created.get("id").asLong();
		assertThat(created.get("name").asString()).isEqualTo("일일 보고");

		final JsonNode preview = readResponse(getAs(cookie, TEMPLATES + "/{id}/preview?title={t}", templateId, "오늘"));
		assertThat(preview.get("content").asString()).startsWith("# 오늘 (");

		final JsonNode note = createdResponse(postJson(TEMPLATES + "/" + templateId + "/notes", cookie,
			body("requestId", newRequestId(), "title", "12월 5일 보고")));
		assertThat(note.get("title").asString()).isEqualTo("12월 5일 보고");
		assertThat(note.get("content").asString()).startsWith("# 12월 5일 보고 (");

		putTemplateContent(cookie, templateId, "# 바뀐 본문");
		final JsonNode reread = readResponse(getAs(cookie, NOTES + "/{id}", note.get("id").asLong()));
		assertThat(reread.get("content").asString()).startsWith("# 12월 5일 보고 (");
	}

	@Test
	@DisplayName("업무일지 템플릿 필드를 미리보기와 새 노트에 반영한다")
	void worklogTemplateFieldsAreRendered() throws Exception {
		final Cookie cookie = loginAs(developer);
		final long templateId = createdResponse(postJson(TEMPLATES, cookie,
			body("requestId", newRequestId(), "scope", "PERSONAL", "kind", "WORKLOG", "name", "업무일지",
				"content", "업무 {{linkedTask}} {{progress}} {{duration}} {{completion}}"))).get("id").asLong();
		final JsonNode preview = readResponse(getAs(cookie,
			TEMPLATES + "/{id}/preview?title={t}&linkedTask={task}&progress={progress}&durationMinutes={duration}&completed={done}",
			templateId, "오늘", "SCRUM-194", 75, 90, true));
		assertThat(preview.get("content").asString()).isEqualTo("업무 SCRUM-194 75% 90분 완료");
		final JsonNode note = createdResponse(postJson(TEMPLATES + "/" + templateId + "/notes", cookie,
			body("requestId", newRequestId(), "title", "오늘", "worklogFields", body("linkedTask", "SCRUM-194", "progress", 75,
				"durationMinutes", 90, "completed", true))));
		assertThat(note.get("content").asString()).isEqualTo("업무 SCRUM-194 75% 90분 완료");
	}

	@Test
	@DisplayName("다른 사용자의 개인 템플릿은 존재를 숨기고 404로 응답한다")
	void otherUsersPersonalTemplateIsHidden() throws Exception {
		final long templateId = createdResponse(postJson(TEMPLATES, loginAs(developer),
			body("requestId", newRequestId(), "scope", "PERSONAL", "kind", "CUSTOM", "name", "비공개", "content", "x"))).get("id").asLong();

		expectError(getAs(loginAs(outsider), TEMPLATES + "/{id}", templateId), ErrorCode.NOTE_TEMPLATE_NOT_FOUND);
	}

	@Test
	@DisplayName("범위와 요청 값이 맞지 않거나 이름이 비면 거부한다")
	void invalidScopeAndNameAreRejected() throws Exception {
		final Cookie cookie = loginAs(developer);
		expectError(postJson(TEMPLATES, cookie, body("requestId", newRequestId(), "scope", "PERSONAL", "kind", "CUSTOM",
			"projectId", 1, "name", "잘못된 범위", "content", "x")), ErrorCode.NOTE_TEMPLATE_SCOPE_INVALID);
		expectError(postJson(TEMPLATES, cookie, body("requestId", newRequestId(), "scope", "PERSONAL", "kind", "CUSTOM",
			"name", "   ", "content", "x")), ErrorCode.NOTE_TEMPLATE_NAME_REQUIRED);
		expectError(postJson(TEMPLATES, cookie, body("requestId", newRequestId(), "scope", "SYSTEM", "kind", "CUSTOM",
			"name", "시스템", "content", "x")), ErrorCode.NOTE_TEMPLATE_FORBIDDEN);
	}

	@Test
	@DisplayName("프로젝트 템플릿은 PM이 만들고, 시스템 기본 템플릿은 관리자 API로만 만든다")
	void projectAndSystemTemplates() throws Exception {
		final long projectId = createProject(validCreateBody("TPL01"));
		final JsonNode projectTemplate = createdResponse(postJson(TEMPLATES, loginAs(creator),
			body("requestId", newRequestId(), "scope", "PROJECT", "projectId", projectId, "kind", "MEETING", "name", "프로젝트 회의록",
				"content", "# {{title}}")));
		assertThat(projectTemplate.get("projectId").asLong()).isEqualTo(projectId);

		final Cookie admin = loginAs(saveUser("tplAdmin01", USER_PASSWORD, SystemRole.SYSTEM_ADMIN, devTeam.getId()));
		final long systemId = createdResponse(postJson(ADMIN_TEMPLATES, admin,
			body("requestId", newRequestId(), "kind", "CUSTOM", "name", "전사 공통", "content", "본문"))).get("id").asLong();

		final JsonNode systemList = readResponse(getAs(loginAs(developer), TEMPLATES + "?scope={s}", "SYSTEM"));
		final List<String> names = new ArrayList<>();
		for (final JsonNode item : systemList.get("items")) {
			names.add(item.get("name").asString());
		}
		assertThat(names).contains("빈 노트", "업무일지", "회의록", "주간 보고서", "진행 보고서", "전사 공통");
		assertThat(names).doesNotContain("기술 문서");

		deleteAs(admin, ADMIN_TEMPLATES + "/{id}", systemId).andExpect(status().isNoContent());
		// 일반 사용자는 관리자 API에 접근할 수 없다(권한 거부는 404로 응답).
		postJson(ADMIN_TEMPLATES, loginAs(developer), body("requestId", newRequestId(), "kind", "CUSTOM", "name", "x", "content", "x"))
			.andExpect(status().isNotFound());
	}

	private static JsonNode createdResponse(final org.springframework.test.web.servlet.ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		return tools.jackson.databind.json.JsonMapper.builder().build().readTree(json).get("response");
	}

	private void putTemplateContent(final Cookie cookie, final long templateId, final String content) throws Exception {
		patchJson(cookie, body("content", content), TEMPLATES + "/{id}", templateId).andExpect(status().isOk());
	}
}
