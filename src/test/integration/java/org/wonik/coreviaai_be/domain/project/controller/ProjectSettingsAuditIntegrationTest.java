package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.audit.AuditAction;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectSettingsAuditIntegrationTest extends ProjectApiTestSupport {

	@Test
	@DisplayName("프로젝트 기본 정보와 액터 배정이 바뀌면 각각 전후 값과 함께 감사 로그를 남긴다")
	void basicInfoAndActorChangesAreAudited() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = createProject(validCreateBody("AUD-1"));
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();

		final var afterBasic = readResponse(patchJson(pm, body(
			"version", version,
			"basicInfo", body(
				"startDate", "2026-12-01",
				"endDate", "2027-06-30",
				"departmentIds", List.of(devTeam.getId()),
				"visibility", "COMPANY"
			)
		), PROJECTS + "/{id}/settings", projectId));
		assertThat(afterBasic.get("endDate").asString()).isEqualTo("2027-06-30");
		assertThat(auditLogs(AuditAction.PROJECT_BASIC_INFO_CHANGED)).hasSize(1);
		assertThat(auditLogs(AuditAction.PROJECT_BASIC_INFO_CHANGED).get(0).getDetails())
			.contains("2027-03-31").contains("2027-06-30");
		assertThat(auditLogs(AuditAction.PROJECT_ACTOR_PERMISSION_CHANGED)).isEmpty();

		patchJson(pm, body(
			"version", afterBasic.get("version").asLong(),
			"actors", List.of("PM", "BUSINESS_OWNER", "DEVELOPER", "QA")
		), PROJECTS + "/{id}/settings", projectId).andExpect(status().isOk());
		assertThat(auditLogs(AuditAction.PROJECT_ACTOR_PERMISSION_CHANGED)).hasSize(1);
		assertThat(auditLogs(AuditAction.PROJECT_ACTOR_PERMISSION_CHANGED).get(0).getDetails()).contains("QA");
		assertThat(auditLogs(AuditAction.PROJECT_BASIC_INFO_CHANGED)).hasSize(1);
	}
}
