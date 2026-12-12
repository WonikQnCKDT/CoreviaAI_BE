package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.JsonNode;

import jakarta.servlet.http.Cookie;

/**
 * FR-PRJ-15 행위 권한 매트릭스의 HTTP·DB 흐름. 판정 규칙 자체는 ProjectActionPolicyTest가 다룬다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectActionPermissionApiIntegrationTest extends ProjectApiTestSupport {

	private static final String MATRIX = PROJECTS + "/{id}/action-permissions";

	@Test
	@DisplayName("새 프로젝트는 기본 IT 매트릭스 102행(액터 6 × 행위 17)을 가진다")
	void newProjectHasDefaultMatrix() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = createProject(validCreateBody("PERM-1"));

		final JsonNode matrix = readResponse(getAs(pm, MATRIX, projectId));

		assertThat(matrix).hasSize(102);
		assertThat(scopeOf(matrix, "PM", "PERMISSION_MANAGE")).isEqualTo("ALL");
		assertThat(scopeOf(matrix, "DEVELOPER", "PERMISSION_MANAGE")).isEqualTo("NONE");
		assertThat(scopeOf(matrix, "DEVELOPER", "TASK_EDIT")).isEqualTo("OWN");
		assertThat(scopeOf(matrix, "PM", "DELIVERABLE_REVIEW")).isEqualTo("NONE");
	}

	@Test
	@DisplayName("PM이 바꾼 칸만 반영하고 변경 전후 값을 감사 로그에 남긴다. 같은 값이면 로그를 남기지 않는다")
	void pmChangesCellAndAudits() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = createProject(validCreateBody("PERM-2"));

		final JsonNode response = readResponse(
			patchJson(pm, request(change("DEVELOPER", "TASK_EDIT", "ALL")), MATRIX, projectId));
		assertThat(scopeOf(response, "DEVELOPER", "TASK_EDIT")).isEqualTo("ALL");
		assertThat(scopeOf(response, "QA", "TASK_EDIT")).isEqualTo("OWN");

		assertThat(auditLogs(AuditAction.PROJECT_ACTOR_PERMISSION_CHANGED)).hasSize(1);
		assertThat(auditLogs(AuditAction.PROJECT_ACTOR_PERMISSION_CHANGED).get(0).getDetails()).contains("TASK_EDIT");

		readResponse(patchJson(pm, request(change("DEVELOPER", "TASK_EDIT", "ALL")), MATRIX, projectId));
		assertThat(auditLogs(AuditAction.PROJECT_ACTOR_PERMISSION_CHANGED)).hasSize(1);
	}

	@Test
	@DisplayName("PM 필수 권한은 PM에게서 낮출 수 없다")
	void pmRequiredPermissionIsProtected() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = createProject(validCreateBody("PERM-3"));

		expectError(patchJson(pm, request(change("PM", "WBS_EDIT", "OWN")), MATRIX, projectId),
			ErrorCode.PM_REQUIRED_PERMISSION_LOCKED);
	}

	@Test
	@DisplayName("PM 전용 행위는 다른 액터에게 줄 수 없고, PM은 산출물 승인 권한을 가질 수 없다")
	void pmOnlyAndSelfApprovalRules() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = createProject(validCreateBody("PERM-4"));

		expectError(patchJson(pm, request(change("DEVELOPER", "PERMISSION_MANAGE", "ALL")), MATRIX, projectId),
			ErrorCode.PM_ONLY_PERMISSION);
		expectError(patchJson(pm, request(change("PM", "DELIVERABLE_REVIEW", "ALL")), MATRIX, projectId),
			ErrorCode.PM_CANNOT_REVIEW_DELIVERABLE);
	}

	@Test
	@DisplayName("PM이 아니면 변경할 수 없고, 비활성 기능과 지정하지 않은 액터는 설정할 수 없다")
	void onlyPmChangesAndDisabledOrUnassignedAreRejected() throws Exception {
		final long projectId = createProject(validCreateBody("PERM-5"));

		expectError(patchJson(loginAs(developer), request(change("DEVELOPER", "TASK_EDIT", "ALL")), MATRIX, projectId),
			ErrorCode.PROJECT_PM_ONLY);

		// validCreateBody는 WBS·KANBAN·DELIVERABLE 기능과 PM·현업 담당자·개발자 액터만 쓴다.
		final Cookie pm = loginAs(creator);
		expectError(patchJson(pm, request(change("DEVELOPER", "FILE_UPLOAD", "ALL")), MATRIX, projectId),
			ErrorCode.ACTION_FEATURE_DISABLED);
		expectError(patchJson(pm, request(change("QA", "TASK_EDIT", "ALL")), MATRIX, projectId),
			ErrorCode.ACTOR_NOT_AVAILABLE);
	}

	@Test
	@DisplayName("같은 액터와 행위를 한 요청에 두 번 넣으면 거부한다")
	void duplicateCellsAreRejected() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = createProject(validCreateBody("PERM-6"));

		expectError(patchJson(pm, request(
			change("DEVELOPER", "TASK_EDIT", "ALL"),
			change("DEVELOPER", "TASK_EDIT", "NONE")
		), MATRIX, projectId), ErrorCode.DUPLICATE_ACTION_PERMISSION);
	}

	@SafeVarargs
	private static Map<String, Object> request(final Map<String, Object>... changes) {
		return body("changes", List.of(changes));
	}

	private static Map<String, Object> change(final String actor, final String action, final String scope) {
		return body("actor", actor, "action", action, "scope", scope);
	}

	private static String scopeOf(final JsonNode matrix, final String actor, final String action) {
		for (final JsonNode row : matrix) {
			if (actor.equals(row.get("actor").asString()) && action.equals(row.get("action").asString())) {
				return row.get("scope").asString();
			}
		}
		throw new IllegalArgumentException("행이 없습니다: " + actor + ":" + action);
	}
}
