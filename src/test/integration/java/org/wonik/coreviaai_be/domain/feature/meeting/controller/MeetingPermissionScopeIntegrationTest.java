package org.wonik.coreviaai_be.domain.feature.meeting.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MeetingPermissionScopeIntegrationTest extends ProjectApiTestSupport {
    private static final String MEETINGS = PROJECTS + "/{id}/meetings";
    private static final String MEETING = MEETINGS + "/{meetingId}";
    private static final String MATRIX = PROJECTS + "/{id}/action-permissions";

    @Test
    void configuredScopeControlsEditingAndDeletingOtherAuthorsMeetings() throws Exception {
        final Map<String, Object> project = validCreateBody("MEET-SCOPE");
        project.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "MEETING"));
        final long projectId = createProject(project);
        final Cookie pm = loginAs(creator);
        final Cookie dev = loginAs(developer);
        final Map<String, Object> create = meeting("original");
        create.put("requestId", UUID.randomUUID().toString());
        final var created = postJson(MEETINGS.replace("{id}", String.valueOf(projectId)), pm, create)
            .andExpect(status().isCreated()).andReturn();
        final long meetingId = jsonMapper.readTree(created.getResponse().getContentAsString()).get("response").get("id").asLong();

        expectError(patchJson(dev, update("own denied", 0), MEETING, projectId, meetingId),
            ErrorCode.MEETING_WRITE_FORBIDDEN);
        changeScope(pm, projectId, "ALL");
        assertThat(readResponse(patchJson(dev, update("allowed", 0), MEETING, projectId, meetingId))
            .get("title").asString()).isEqualTo("allowed");
        changeScope(pm, projectId, "NONE");
        expectError(deleteAs(dev, MEETING, projectId, meetingId), ErrorCode.PROJECT_ACTION_FORBIDDEN);
        changeScope(pm, projectId, "ALL");
        deleteAs(dev, MEETING, projectId, meetingId).andExpect(status().isNoContent());
    }

    private void changeScope(final Cookie pm, final long projectId, final String scope) throws Exception {
        readResponse(patchJson(pm, body("changes", List.of(body("actor", "DEVELOPER", "action", "MEETING_EDIT",
            "scope", scope))), MATRIX, projectId));
    }

    private static Map<String, Object> meeting(final String title) {
        return body("title", title, "heldAt", "2026-11-24T00:00:00Z", "content", null,
            "attendees", List.of(), "decisions", List.of(), "actionItems", List.of());
    }

    private static Map<String, Object> update(final String title, final long version) {
        final Map<String, Object> result = meeting(title);
        result.put("version", version);
        return result;
    }
}
