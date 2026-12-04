package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectTemplateApiIntegrationTest extends ProjectApiTestSupport {

	private static final String TEMPLATES = "/api/admin/project-templates";

	@Test
	@DisplayName("템플릿 수정은 이후 생성에만 적용되고, 빈 단계에는 필수 산출물을 둘 수 없다")
	void templateEditAppliesOnlyToFutureProjects() throws Exception {
		final Cookie admin = loginOk(
			saveUser("tpladmin", "Adm1n-pass!", SystemRole.SYSTEM_ADMIN, null).getLoginId(),
			"Adm1n-pass!"
		);
		final Cookie user = loginAs(creator);
		expectError(getAs(user, TEMPLATES), ErrorCode.NOT_FOUND);

		final long beforeId = readResponse(create(user, validCreateBody("TPL-BEFORE"))).get("id").asLong();
		assertThat(readResponse(getAs(user, PROJECTS + "/" + beforeId + "/phases"))).hasSize(5);

		final Map<String, Object> original = originalItTemplate();
		try {
			putJson(admin, changedItTemplate(), TEMPLATES + "/IT_PROJECT")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.response.phases.length()").value(1))
				.andExpect(jsonPath("$.response.requiredDeliverables[0].name").value("요구사항 정의서"));
			assertThat(auditLogs(AuditAction.PROJECT_TEMPLATE_CHANGED)).hasSize(1);

			assertThat(readResponse(getAs(user, PROJECTS + "/" + beforeId + "/phases"))).hasSize(5);
			getAs(user, PROJECTS + "/creation-options")
				.andExpect(jsonPath("$.response.templates[1].defaultPhases.length()").value(1));

			final long afterId = readResponse(create(user, validCreateBody("TPL-AFTER"))).get("id").asLong();
			final var afterPhases = readResponse(getAs(user, PROJECTS + "/" + afterId + "/phases"));
			assertThat(afterPhases).hasSize(1);
			assertThat(afterPhases.get(0).get("name").asString()).isEqualTo("기획");

			expectError(putJson(admin, emptyTemplateWithDeliverable(), TEMPLATES + "/EMPTY"), ErrorCode.INVALID_TEMPLATE_CONFIG);
			expectError(putJson(admin, changedItTemplate(), TEMPLATES + "/IT_PROJECT"), ErrorCode.CONCURRENT_MODIFICATION);
		} finally {
			putJson(admin, original, TEMPLATES + "/IT_PROJECT").andExpect(status().isOk());
		}
	}

	@Test
	@DisplayName("빈 템플릿에는 단계를 둘 수 없다(SCRUM-173): 단계가 있는 기본값으로 저장하면 400 INVALID_TEMPLATE_CONFIG")
	void emptyTemplateCannotHavePhases() throws Exception {
		final Cookie admin = loginOk(
			saveUser("tplempty", "Adm1n-pass!", SystemRole.SYSTEM_ADMIN, null).getLoginId(),
			"Adm1n-pass!"
		);

		expectError(putJson(admin, emptyTemplateWithPhase("분석"), TEMPLATES + "/EMPTY"), ErrorCode.INVALID_TEMPLATE_CONFIG);
	}

	@Test
	@DisplayName("템플릿 기본 권한은 그 템플릿의 새 프로젝트 권한 행렬에 들어가고, 명시하지 않은 칸은 공통 기본값을 따른다(SCRUM-188)")
	void templateDefaultPermissionsSeedNewProjectMatrix() throws Exception {
		final Cookie admin = loginOk(
			saveUser("tplperm", "Adm1n-pass!", SystemRole.SYSTEM_ADMIN, null).getLoginId(),
			"Adm1n-pass!"
		);
		final String suffix = String.valueOf(System.nanoTime() % 100_000_000L);
		final String key = "PERM" + suffix;

		// 기능이 꺼진 행위(BOARD_POST, 게시판 기능 없음)는 템플릿 기본 권한으로 둘 수 없다.
		expectError(postJson(TEMPLATES, admin, permissionTemplate(key, "BOARD_POST")), ErrorCode.ACTION_FEATURE_DISABLED);
		postJson(TEMPLATES, admin, permissionTemplate(key, "MEETING_EDIT")).andExpect(status().isOk());

		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, permissionProjectBody("PJ" + suffix, key))).get("id").asLong();
		final JsonNode matrix = readResponse(getAs(pm, PROJECTS + "/" + projectId + "/action-permissions"));

		assertScope(matrix, "DEVELOPER", "MEETING_EDIT", "NONE");
		assertScope(matrix, "DEVELOPER", "TASK_EDIT", "OWN");
	}

	private Map<String, Object> permissionTemplate(final String key, final String action) {
		return body(
			"templateKey", key,
			"name", "권한 템플릿",
			"methodology", "WATERFALL",
			"departmentType", "SW",
			"phases", List.of("분석"),
			"actors", List.of("PM", "DEVELOPER"),
			"features", List.of("WBS", "MEETING"),
			"requiredDeliverables", List.of(),
			"defaultPermissions", List.of(body("actor", "DEVELOPER", "action", action, "scope", "NONE"))
		);
	}

	private Map<String, Object> permissionProjectBody(final String code, final String templateKey) {
		return body(
			"name", "권한 템플릿 적용 프로젝트",
			"code", code,
			"startDate", "2026-12-01",
			"endDate", "2027-03-31",
			"departmentIds", List.of(devTeam.getId()),
			"visibility", "COMPANY",
			"template", templateKey,
			"methodology", "WATERFALL",
			"departmentType", "SW",
			"actors", List.of("PM", "DEVELOPER"),
			"features", List.of("WBS", "MEETING"),
			"members", List.of(member(developer.getId(), "DEVELOPER"))
		);
	}

	private static void assertScope(final JsonNode matrix, final String actor, final String action, final String scope) {
		for (final JsonNode row : matrix) {
			if (actor.equals(row.get("actor").asString()) && action.equals(row.get("action").asString())) {
				assertThat(row.get("scope").asString()).isEqualTo(scope);
				return;
			}
		}
		throw new AssertionError(actor + ":" + action + " 행이 권한 행렬에 없습니다");
	}

	private Map<String, Object> emptyTemplateWithPhase(final String phase) {
		return body(
			"version", 1,
			"name", "빈 템플릿",
			"methodology", "NONE",
			"phases", List.of(phase),
			"actors", List.of("PM"),
			"features", List.of("MEETING", "FILE"),
			"requiredDeliverables", List.of()
		);
	}

	private Map<String, Object> changedItTemplate() {
		return body(
			"version", 0,
			"name", "IT 프로젝트 템플릿",
			"methodology", "WATERFALL",
			"departmentType", "SW",
			"phases", List.of("기획"),
			"actors", List.of("PM", "DEVELOPER"),
			"features", List.of("WBS", "KANBAN"),
			"requiredDeliverables", List.of(body("phaseName", "기획", "name", "요구사항 정의서"))
		);
	}

	private Map<String, Object> originalItTemplate() {
		return body(
			"version", 1,
			"name", "IT 프로젝트 템플릿",
			"methodology", "WATERFALL",
			"departmentType", "SW",
			"phases", List.of("분석", "설계", "개발", "테스트", "이행"),
			"actors", List.of("PM", "BUSINESS_OWNER", "DEVELOPER", "QA"),
			"features", List.of("WBS", "KANBAN", "BOARD", "MEETING", "DELIVERABLE", "ISSUE", "FILE", "NOTE"),
			"requiredDeliverables", List.of()
		);
	}

	private Map<String, Object> emptyTemplateWithDeliverable() {
		return body(
			"version", 1,
			"name", "빈 템플릿",
			"methodology", "NONE",
			"phases", List.of(),
			"actors", List.of("PM"),
			"features", List.of("MEETING", "FILE"),
			"requiredDeliverables", List.of(body("phaseName", "분석", "name", "요구사항 정의서"))
		);
	}
}
