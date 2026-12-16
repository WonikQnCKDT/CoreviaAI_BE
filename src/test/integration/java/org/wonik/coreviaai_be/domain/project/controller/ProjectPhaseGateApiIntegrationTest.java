package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectPhaseGateApiIntegrationTest extends ProjectApiTestSupport {

	@Test
	@DisplayName("단계 전환은 승인 없이 가능하고, 게이트는 완료 후 승인 액터만 반려 의견과 함께 판정한다")
	void transitionsAndRejectedGateWithHistory() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, validCreateBody("GATE-1"))).get("id").asLong();
		final long phaseId = phasesOf(pm, projectId).get(0).get("id").asLong();
		final String base = PROJECTS + "/" + projectId + "/phases/" + phaseId;

		expectError(postJson(base + "/complete", pm, body("requestId", newRequestId())), ErrorCode.PHASE_STATUS_INVALID);
		final var started = readResponse(postJson(base + "/start", pm, body("requestId", newRequestId())));
		assertThat(started.get("status").asString()).isEqualTo("IN_PROGRESS");
		assertThat(started.get("actualStartDate").isNull()).isFalse();
		expectError(postJson(base + "/start", pm, body("requestId", newRequestId())), ErrorCode.PHASE_STATUS_INVALID);
		expectError(postJson(base + "/gate-decision", loginAs(businessOwner), body("requestId", newRequestId(), "decision", "PASS")),
			ErrorCode.PHASE_NOT_COMPLETED);
		final var completed = readResponse(postJson(base + "/complete", pm, body("requestId", newRequestId())));
		assertThat(completed.get("status").asString()).isEqualTo("COMPLETED");
		assertThat(completed.get("gateStatus").asString()).isEqualTo("PENDING");
		assertThat(completed.get("actualEndDate").isNull()).isFalse();

		expectError(postJson(base + "/gate-decision", pm, body("requestId", newRequestId(), "decision", "PASS")),
			ErrorCode.GATE_DECISION_NOT_ALLOWED);
		final Cookie developerCookie = loginAs(developer);
		expectError(postJson(base + "/gate-decision", developerCookie, body("requestId", newRequestId(), "decision", "PASS")),
			ErrorCode.PROJECT_ACTION_FORBIDDEN);

		final Cookie approverCookie = loginAs(businessOwner);
		expectError(postJson(base + "/gate-decision", approverCookie, body("requestId", newRequestId(), "decision", "REJECT")),
			ErrorCode.GATE_COMMENT_REQUIRED);
		final var rejected = readResponse(postJson(base + "/gate-decision", approverCookie,
			body("requestId", newRequestId(), "decision", "REJECT", "comment", "  산출물 보완 필요  ")));
		assertThat(rejected.get("gateStatus").asString()).isEqualTo("REJECTED");
		expectError(postJson(base + "/gate-decision", approverCookie, body("requestId", newRequestId(), "decision", "PASS")),
			ErrorCode.GATE_ALREADY_DECIDED);

		final var histories = readResponse(getAs(pm, PROJECTS + "/{id}/phases/{phaseId}/gate-histories",
			projectId, phaseId));
		final var items = histories.get("items");
		assertThat(items.size()).isEqualTo(3);
		assertThat(items.get(0).get("eventType").asString()).isEqualTo("GATE_REJECTED");
		assertThat(items.get(0).get("decisionComment").asString()).isEqualTo("산출물 보완 필요");
		assertThat(items.get(0).get("decidedByName").asString()).isEqualTo(businessOwner.getName());
		assertThat(items.get(2).get("eventType").asString()).isEqualTo("PHASE_STARTED");
		assertThat(auditLogs(AuditAction.PROJECT_PHASE_GATE_DECIDED)).hasSize(1);
	}

	@Test
	@DisplayName("게이트를 통과시키면 단계 게이트가 PASSED가 되고, 이력에 통과가 남는다")
	void passingGateRecordsDecision() throws Exception {
		final Cookie pm = loginAs(creator);
		final long projectId = readResponse(create(pm, validCreateBody("GATE-2"))).get("id").asLong();
		final long phaseId = phasesOf(pm, projectId).get(1).get("id").asLong();
		final String base = PROJECTS + "/" + projectId + "/phases/" + phaseId;

		postJson(base + "/start", pm, body("requestId", newRequestId())).andExpect(status().isOk());
		postJson(base + "/complete", pm, body("requestId", newRequestId())).andExpect(status().isOk());
		final var passed = readResponse(postJson(base + "/gate-decision", loginAs(businessOwner),
			body("requestId", newRequestId(), "decision", "PASS")));
		assertThat(passed.get("gateStatus").asString()).isEqualTo("PASSED");
		final var histories = readResponse(getAs(pm, PROJECTS + "/{id}/phases/{phaseId}/gate-histories",
			projectId, phaseId));
		assertThat(histories.get("items").get(0).get("eventType").asString()).isEqualTo("GATE_PASSED");
		assertThat(histories.get("items").get(0).get("approverActor").asString()).isEqualTo("BUSINESS_OWNER");
	}
}
