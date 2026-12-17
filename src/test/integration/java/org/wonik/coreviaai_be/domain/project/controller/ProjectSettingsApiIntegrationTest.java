package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectSettingsApiIntegrationTest extends ProjectApiTestSupport {

	@Autowired
	private WbsTaskRepository taskRepository;

	@Test
	void enablingGateRequiresAnAuthorizedActorAndRollsBackOnFailure() throws Exception {
		final Cookie pm = loginAs(creator);
		final Map<String, Object> initial = validCreateBody("SET-ENABLE");
		initial.put("features", List.of("WBS"));
		initial.remove("gateApproverActor");
		final long id = readResponse(create(pm, initial)).get("id").asLong();
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", id)).get("version").asLong();
		expectError(patchJson(pm, settings(version, "features", List.of("WBS", "DELIVERABLE")),
			PROJECTS + "/{id}/settings", id), ErrorCode.GATE_APPROVER_REQUIRED);
		assertThat(readResponse(getAs(pm, PROJECTS + "/{id}", id)).get("features").valueStream()
			.map(node -> node.asString()).toList()).containsExactly("WBS");
		final var updated = readResponse(patchJson(pm, body("version", version,
			"features", List.of("WBS", "DELIVERABLE"), "gateApprover", body("actor", "BUSINESS_OWNER")),
			PROJECTS + "/{id}/settings", id));
		assertThat(updated.get("features").valueStream().map(node -> node.asString()).toList())
			.contains("WBS", "DELIVERABLE");
		assertThat(phasesOf(pm, id).get(0).get("gateApproverActor").asString()).isEqualTo("BUSINESS_OWNER");
	}

	@Test
	void rejectsApprovalActorWithoutReviewPermissionAndProtectsAssignedActor() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, validCreateBody("GATE-SEC"))).get("id").asLong();
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		expectError(patchJson(pm, body("version", version, "gateApprover", body("actor", "DEVELOPER")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.ACTOR_NOT_AVAILABLE);
		expectError(patchJson(pm, body("version", version, "actors", List.of("PM", "DEVELOPER")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.ACTOR_HAS_MEMBERS);
		expectError(patchJson(pm, body("changes", List.of(body("actor", "BUSINESS_OWNER", "action", "DELIVERABLE_REVIEW", "scope", "NONE"))),
			PROJECTS + "/{id}/action-permissions", projectId), ErrorCode.GATE_APPROVER_REQUIRED);
	}

	@Test
	@DisplayName("PM만 프로젝트 설정을 바꾸고 같은 기능 목록을 보내면 기능 이력을 추가하지 않는다")
	void pmChangesOtherSettingsWithUnchangedFeatures() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, validCreateBody("SET-1"))).get("id").asLong();
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		final int columnsBefore = jdbcTemplate.queryForObject(
			"select count(*) from board_columns where project_id = ?", Integer.class, projectId);

		expectError(patchJson(loginAs(developer), settings(version, "features", List.of("WBS")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.PROJECT_PM_ONLY);
		expectError(patchJson(loginOk(
			saveUser("setadmin", "Adm1n-pass!", SystemRole.SYSTEM_ADMIN, null).getLoginId(), "Adm1n-pass!"),
			settings(version, "features", List.of("WBS")), PROJECTS + "/{id}/settings", projectId), ErrorCode.NOT_FOUND);

		final var updated = readResponse(patchJson(pm, body(
			"version", version,
			"basicInfo", body(
				"startDate", "2026-12-15",
				"endDate", null,
				"departmentIds", List.of(devTeam.getId(), salesTeam.getId()),
				"visibility", "DEPARTMENT"
			),
			"features", List.of("DELIVERABLE", "KANBAN", "WBS"),
			"actors", List.of("PM", "BUSINESS_OWNER", "DEVELOPER", "QA"),
			"gateApprover", body("actor", "QA")
		), PROJECTS + "/{id}/settings", projectId));
		assertThat(updated.get("endDate").isNull()).isTrue();
		assertThat(updated.get("visibility").asString()).isEqualTo("DEPARTMENT");
		assertThat(updated.get("features")).hasSize(3);
		assertThat(updated.get("version").asLong()).isGreaterThan(version);

		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from board_columns where project_id = ?", Integer.class, projectId)).isEqualTo(columnsBefore);
		assertThat(readResponse(getAs(pm, PROJECTS + "/{id}/phases", projectId)).get(0).get("gateApproverActor").asString())
			.isEqualTo("QA");

		getAs(pm, PROJECTS + "/{id}/setting-histories", projectId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.items.length()").value(3))
			.andExpect(jsonPath("$.response.items[0].changedByName").value(creator.getName()))
			.andExpect(jsonPath("$.response.items[0].before").exists())
			.andExpect(jsonPath("$.response.items[0].after").exists());
		assertThat(auditLogs(AuditAction.PROJECT_SETTINGS_CHANGED)).hasSize(1);

		expectError(patchJson(pm, body(
			"version", updated.get("version").asLong(),
			"actors", List.of("PM", "DEVELOPER")
		), PROJECTS + "/{id}/settings", projectId), ErrorCode.ACTOR_HAS_MEMBERS);
		expectError(patchJson(pm, body("version", version, "features", List.of("MEETING")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.CONCURRENT_MODIFICATION);
	}

	@Test
	@DisplayName("기능을 끄면 접근이 차단되고 다시 켜면 기존 데이터가 유지된다")
	void featureConfigurationCanBeChangedWithoutLosingData() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, validCreateBody("SET-FIXED"))).get("id").asLong();
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		final int columnsBefore = jdbcTemplate.queryForObject(
			"select count(*) from board_columns where project_id = ?", Integer.class, projectId);
		final Long columnId = jdbcTemplate.queryForObject(
			"select min(id) from board_columns where project_id = ?", Long.class, projectId);
		jdbcTemplate.update("update board_columns set name = ? where id = ?", "보존할 컬럼", columnId);

		final var disabled = readResponse(patchJson(pm, settings(version, "features", List.of("WBS", "DELIVERABLE")),
			PROJECTS + "/{id}/settings", projectId));
		expectError(getAs(pm, PROJECTS + "/{id}/board", projectId), ErrorCode.FEATURE_DISABLED);
		assertThat(jdbcTemplate.queryForObject("select count(*) from board_columns where project_id = ?",
			Integer.class, projectId)).isEqualTo(columnsBefore);
		final var enabled = readResponse(patchJson(pm, settings(disabled.get("version").asLong(), "features",
			List.of("WBS", "KANBAN", "DELIVERABLE", "MEETING")), PROJECTS + "/{id}/settings", projectId));
		getAs(pm, PROJECTS + "/{id}/board", projectId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.columns.length()").value(columnsBefore));
		assertThat(jdbcTemplate.queryForObject("select name from board_columns where id = ?", String.class, columnId))
			.isEqualTo("보존할 컬럼");
		getAs(pm, PROJECTS + "/{id}/meetings", projectId).andExpect(status().isOk());
		getAs(pm, PROJECTS + "/{id}", projectId)
			.andExpect(jsonPath("$.response.version").value(enabled.get("version").asLong()))
			.andExpect(jsonPath("$.response.features.length()").value(4));
		assertThat(auditLogs(AuditAction.PROJECT_SETTINGS_CHANGED)).hasSize(2);
		getAs(pm, PROJECTS + "/{id}/setting-histories", projectId)
			.andExpect(jsonPath("$.response.items.length()").value(2));
		expectError(patchJson(pm, settings(version, "features", List.of()), PROJECTS + "/{id}/settings", projectId),
			ErrorCode.CONCURRENT_MODIFICATION);
	}

	@Test
	@DisplayName("칸반 기능 변경 후에도 쓰기 권한과 비활성 기능 차단이 적용된다")
	void kanbanWriteAuthorizationFollowsFeatureChanges() throws Exception {
		final Cookie pm = loginAs(creator);
		final Cookie member = loginAs(developer);
		final long projectId = readResponse(create(pm, validCreateBody("SET-GATE"))).get("id").asLong();
		final String columnsUrl = "/api/projects/" + projectId + "/board/columns";
		final Map<String, Object> column = body("name", "검토", "statusCategory", "REVIEW", "wipLimit", null);
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		final var disabled = readResponse(patchJson(pm, settings(version, "features", List.of("WBS", "DELIVERABLE")),
			PROJECTS + "/{id}/settings", projectId));
		expectError(postJson(columnsUrl, pm, column), ErrorCode.FEATURE_DISABLED);
		readResponse(patchJson(pm, settings(disabled.get("version").asLong(), "features",
			List.of("WBS", "KANBAN", "DELIVERABLE")), PROJECTS + "/{id}/settings", projectId));
		postJson(columnsUrl, pm, column).andExpect(status().isOk());
		expectError(postJson(columnsUrl, member, column), ErrorCode.PROJECT_PM_ONLY);
	}

	@Test
	void incompatibleFeatureAndApproverChangeRollsBackTogether() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, validCreateBody("SET-ATOMIC"))).get("id").asLong();
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		expectError(patchJson(pm, body("version", version, "features", List.of("WBS"),
			"gateApprover", body("actor", "BUSINESS_OWNER")), PROJECTS + "/{id}/settings", projectId),
			ErrorCode.FEATURE_DISABLED);
		getAs(pm, PROJECTS + "/{id}", projectId)
			.andExpect(jsonPath("$.response.version").value(version))
			.andExpect(jsonPath("$.response.features.length()").value(3));
		getAs(pm, PROJECTS + "/{id}/board", projectId).andExpect(status().isOk());
		assertThat(auditLogs(AuditAction.PROJECT_SETTINGS_CHANGED)).isEmpty();
	}

	@Test
	void lastPhaseCanOnlyBeDeletedWhenDeliverableIsDisabled() throws Exception {
		final Cookie pm = loginAs(creator);
		for (final boolean enabled : List.of(true, false)) {
			final Map<String, Object> request = validCreateBody("ONE-PHASE-" + enabled);
			request.put("phases", List.of("검토"));
			request.put("features", enabled ? List.of("DELIVERABLE") : List.of("WBS"));
			if (!enabled) {
				request.put("gateApproverActor", null);
			}
			final long projectId = readResponse(create(pm, request)).get("id").asLong();
			final var phases = readResponse(getAs(pm, PROJECTS + "/{id}/phases", projectId));
			final long phaseId = phases.get(0).get("id").asLong();
			final var result = deleteAs(pm, PROJECTS + "/{id}/phases/{phaseId}", projectId, phaseId);
			if (enabled) {
				expectError(result, ErrorCode.PROJECT_PHASE_REQUIRED_BY_FEATURE);
				assertThat(readResponse(getAs(pm, PROJECTS + "/{id}/phases", projectId))).hasSize(1);
			} else {
				result.andExpect(status().isOk());
			}
		}
	}

	@Test
	@DisplayName("운영 방식은 설정 변경으로 바꿀 수 없다(별도 변경 항목 제거, 최종안 FR-PRJ-14)")
	void methodologyIsNotAChangeableSettingSection() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, validCreateBody("SET-2"))).get("id").asLong();
		final var before = readResponse(getAs(pm, PROJECTS + "/{id}", projectId));
		final long version = before.get("version").asLong();

		expectError(patchJson(pm, body("version", version, "methodology", "NONE"),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.INVALID_PROJECT_SETTINGS);
		final var after = readResponse(getAs(pm, PROJECTS + "/{id}", projectId));
		assertThat(after.get("methodology").asString()).isEqualTo(before.get("methodology").asString());
	}

	@Test
	@DisplayName("멤버가 여러 액터를 맡고 있으면 그중 하나를 해제할 수 없다(FR-PRJ-04 복수 액터)")
	void actorHeldThroughAdditionalRoleCannotBeRemoved() throws Exception {
		final Cookie pm = loginAs(creator);
		final Map<String, Object> body = validCreateBody("SET-4");
		body.put("templateId", 1L);
		body.put("methodology", "NONE");
		body.put("features", List.of("MEETING", "FILE"));
		body.remove("gateApproverActor");
		body.put("members", List.of(
			member(developer.getId(), "DEVELOPER"),
			member(businessOwner.getId(), "DEVELOPER")
		));
		final long projectId = readResponse(create(pm, body)).get("id").asLong();
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
		final long memberId = jdbcTemplate.queryForObject(
			"select id from project_members where project_id = ? and user_id = ?", Long.class,
			projectId, businessOwner.getId());
		jdbcTemplate.update(
			"insert into project_member_actors (project_member_id, actor, created_at, updated_at) "
				+ "values (?, ?, now(), now())", memberId, "BUSINESS_OWNER");

		expectError(patchJson(pm, body("version", version, "actors", List.of("PM", "DEVELOPER")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.ACTOR_HAS_MEMBERS);
	}

	@Test
	@DisplayName("바꿀 설정이 없으면 거절하고, 단계가 없으면 게이트 승인자를 지정할 수 없다")
	void rejectsEmptyChangeAndApproverWithoutPhases() throws Exception {
		final Cookie pm = loginAs(creator);
		final Map<String, Object> empty = validCreateBody("SET-3");
		empty.put("templateId", 1L);
		empty.put("methodology", "NONE");
		empty.put("features", List.of("MEETING", "FILE"));
		empty.put("actors", List.of("PM"));
		empty.put("members", List.of());
		empty.remove("gateApproverActor");
		final long projectId = readResponse(create(pm, empty)).get("id").asLong();
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();

		expectError(patchJson(pm, body("version", version), PROJECTS + "/{id}/settings", projectId),
			ErrorCode.INVALID_PROJECT_SETTINGS);
		expectError(patchJson(pm, body("version", version, "gateApprover", body("actor", "BUSINESS_OWNER")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.FEATURE_DISABLED);
		expectError(patchJson(pm, settings(version, "features", List.of("DELIVERABLE")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.FEATURE_NOT_AVAILABLE);
	}

	private static Map<String, Object> settings(final long version, final String field, final Object value) {
		return body("version", version, field, value);
	}
}
