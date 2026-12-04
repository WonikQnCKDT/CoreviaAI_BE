package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectFeatureDependencyApiIntegrationTest extends ProjectApiTestSupport {
    @Test
    void creationRejectsKanbanWithoutWbsAndAllowsBoth() throws Exception {
        final var cookie = loginAs(creator);
        final Map<String, Object> invalid = validCreateBody("DEP-BAD");
        invalid.put("features", List.of("KANBAN"));
        invalid.remove("gateApproverActor");
        expectError(create(cookie, invalid), ErrorCode.WBS_FEATURE_REQUIRED);
        final Map<String, Object> valid = validCreateBody("DEP-OK");
        valid.put("features", List.of("WBS", "KANBAN"));
        valid.remove("gateApproverActor");
        create(cookie, valid).andExpect(status().isOk());
    }

    @Test
    void settingsRejectRemovingWbsWhileKanbanRemainsWithoutChangingStoredFeatures() throws Exception {
        final var pm = loginAs(creator);
        final long projectId = readResponse(create(pm, validCreateBody("DEP-SET"))).get("id").asLong();
        final long version = readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("version").asLong();
        expectError(patchJson(pm, body("version", version, "features", List.of("KANBAN")),
            PROJECTS + "/{id}/settings", projectId), ErrorCode.WBS_FEATURE_REQUIRED);
        assertThat(readResponse(getAs(pm, PROJECTS + "/{id}", projectId)).get("features").valueStream()
            .map(value -> value.asString()).toList()).containsExactly("WBS", "KANBAN", "DELIVERABLE");
        patchJson(pm, body("version", version, "features", List.of("WBS")),
            PROJECTS + "/{id}/settings", projectId).andExpect(status().isOk());
    }

    @Test
    void templateRejectsKanbanWithoutWbsAndEmptySeedDoesNotSelectKanban() throws Exception {
        final var admin = loginOk(saveUser("tpldep", USER_PASSWORD, SystemRole.SYSTEM_ADMIN, null).getLoginId(), USER_PASSWORD);
        final var user = loginAs(creator);
        final var templates = readResponse(getAs(user, PROJECTS + "/creation-options")).get("templates");
        assertThat(templates.valueStream().filter(node -> node.get("value").asString().equals("EMPTY"))
            .findFirst().orElseThrow().get("defaultFeatures").valueStream().map(node -> node.asString()).toList())
            .doesNotContain("KANBAN");
        final long version = jdbcTemplate.queryForObject(
            "SELECT version FROM project_templates WHERE template_key = ?", Long.class, "IT_PROJECT");
        final var template = body("version", version, "name", "IT", "methodology", "WATERFALL",
            "departmentType", "SW", "phases", List.of("준비"), "actors", List.of("PM"),
            "features", List.of("KANBAN"), "requiredDeliverables", List.of());
        expectError(putJson(admin, template, "/api/admin/project-templates/IT_PROJECT"), ErrorCode.WBS_FEATURE_REQUIRED);
    }
}
