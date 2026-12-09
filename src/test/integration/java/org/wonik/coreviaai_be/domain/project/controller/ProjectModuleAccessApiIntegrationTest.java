package org.wonik.coreviaai_be.domain.project.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectModuleAccessApiIntegrationTest extends ProjectApiTestSupport {

	@Test
	@DisplayName("이슈·게시판·산출물·노트는 기능을 끄면 404이고, 켜면 빈 목록이다")
	void disabledFeatureBlocksModuleApi() throws Exception {
		final Cookie pm = loginAs(creator);
		final Map<String, Object> off = validCreateBody("MOD-OFF");
		off.put("features", List.of("WBS"));
		off.put("gateApproverActor", null);
		final long disabledId = createProject(off);

		expectError(getAs(pm, PROJECTS + "/{id}/issues", disabledId), ErrorCode.FEATURE_DISABLED);
		expectError(getAs(pm, PROJECTS + "/{id}/posts", disabledId), ErrorCode.FEATURE_DISABLED);
		expectError(getAs(pm, PROJECTS + "/{id}/deliverables", disabledId), ErrorCode.FEATURE_DISABLED);
		expectError(getAs(pm, PROJECTS + "/{id}/notes", disabledId), ErrorCode.FEATURE_DISABLED);

		final Map<String, Object> on = validCreateBody("MOD-ON");
		on.put("features", List.of("ISSUE", "BOARD", "DELIVERABLE", "NOTE"));
		final long enabledId = createProject(on);
		getAs(pm, PROJECTS + "/{id}/posts", enabledId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.items.length()").value(0));
		for (final String path : List.of("issues", "deliverables", "notes")) {
		getAs(pm, PROJECTS + "/{id}/issues", enabledId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.items.length()").value(0));
		for (final String path : List.of("posts", "deliverables", "notes")) {
			getAs(pm, PROJECTS + "/{id}/" + path, enabledId)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.response.length()").value(0));
		}
	}

	@Test
	@DisplayName("산출물·게이트를 끄면 게이트 승인자 변경을 막는다")
	void gateApproverRequiresDeliverableFeature() throws Exception {
		final Cookie pm = loginAs(creator);
		final Map<String, Object> body = validCreateBody("GATE-OFF");
		body.put("features", List.of("WBS"));
		body.put("gateApproverActor", null);
		final long projectId = createProject(body);
		final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();

		expectError(patchJson(pm, Map.of("version", version, "gateApprover", Map.of("actor", "BUSINESS_OWNER")),
			PROJECTS + "/{id}/settings", projectId), ErrorCode.FEATURE_DISABLED);
	}
}
