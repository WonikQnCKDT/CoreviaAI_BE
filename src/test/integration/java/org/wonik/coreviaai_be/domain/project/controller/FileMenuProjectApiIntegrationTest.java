package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** 파일 메뉴 프로젝트 목록(SCRUM-206, GET /api/me/file-projects). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FileMenuProjectApiIntegrationTest extends ProjectApiTestSupport {

	private static final String PATH = "/api/me/file-projects";

	@Test
	@DisplayName("내가 멤버이고 FILE 기능이 켜진 프로젝트만 이름·id 오름차순으로 주며, 보관·FILE 꺼짐·비멤버 프로젝트는 뺀다")
	void listsMemberFileProjectsInNameOrder() throws Exception {
		final long sameNameFirst = project("FM-1", "나 프로젝트", true);
		final long first = project("FM-2", "가 프로젝트", true);
		final long sameNameSecond = project("FM-3", "나 프로젝트", true);
		project("FM-4", "다 기능 꺼짐", false);
		final long archived = project("FM-5", "라 보관됨", true);
		jdbcTemplate.update("update projects set archived_at = current_timestamp where id = ?", archived);
		final Map<String, Object> noDeveloper = fileBody("FM-6", "마 비멤버");
		noDeveloper.put("members", List.of(member(businessOwner.getId(), "BUSINESS_OWNER")));
		createProject(noDeveloper);

		final JsonNode items = readResponse(getAs(loginAs(developer), PATH));
		assertThat(items.valueStream().map(item -> item.get("projectId").asLong()).toList())
			.containsExactly(first, sameNameFirst, sameNameSecond);
		final JsonNode item = items.get(0);
		assertThat(item.get("code").asString()).isEqualTo("FM-2");
		assertThat(item.get("name").asString()).isEqualTo("가 프로젝트");
		assertThat(item.get("pm").asBoolean()).isFalse();
		assertThat(item.get("canUpload").asBoolean()).isTrue();
	}

	@Test
	@DisplayName("PM이면 pm=true이고, 행위 권한에서 FILE_UPLOAD를 NONE으로 낮춘 액터는 canUpload=false다")
	void reflectsPmAndUploadPermission() throws Exception {
		final long projectId = project("FM-7", "권한 확인", true);
		final Cookie pm = loginAs(creator);
		readResponse(patchJson(pm,
			body("changes", List.of(body("actor", "DEVELOPER", "action", "FILE_UPLOAD", "scope", "NONE"))),
			PROJECTS + "/{id}/action-permissions", projectId));

		final JsonNode pmItem = readResponse(getAs(pm, PATH)).get(0);
		assertThat(pmItem.get("pm").asBoolean()).isTrue();
		assertThat(pmItem.get("canUpload").asBoolean()).isTrue();

		final JsonNode devItem = readResponse(getAs(loginAs(developer), PATH)).get(0);
		assertThat(devItem.get("pm").asBoolean()).isFalse();
		assertThat(devItem.get("canUpload").asBoolean()).isFalse();
	}

	@Test
	@DisplayName("멤버인 프로젝트가 없으면 빈 배열이다(경영진 포함)")
	void returnsEmptyWithoutMemberships() throws Exception {
		project("FM-8", "남의 프로젝트", true);
		assertThat(readResponse(getAs(loginAs(outsider), PATH)).size()).isZero();
		assertThat(readResponse(getAs(loginAs(itExecutive), PATH)).size()).isZero();
	}

	@Test
	@DisplayName("시스템 관리자는 404 NOT_FOUND, 로그인하지 않으면 401이다")
	void blocksSystemAdminAndAnonymous() throws Exception {
		final Cookie admin = loginAs(saveUser("sysadmin02", USER_PASSWORD, SystemRole.SYSTEM_ADMIN, null));
		expectError(getAs(admin, PATH), ErrorCode.NOT_FOUND);
		getAs(null, PATH).andExpect(status().isUnauthorized());
	}

	private long project(final String code, final String name, final boolean fileEnabled) throws Exception {
		final Map<String, Object> body = fileBody(code, name);
		if (!fileEnabled) {
			body.put("features", List.of("WBS"));
		}
		return createProject(body);
	}

	/** 개발자·현업 담당자를 멤버로 둔 FILE 프로젝트 생성 본문. */
	private Map<String, Object> fileBody(final String code, final String name) {
		final Map<String, Object> body = validCreateBody(code);
		body.put("name", name);
		body.put("features", List.of("WBS", "FILE"));
		body.put("gateApproverActor", null);
		return body;
	}
}
