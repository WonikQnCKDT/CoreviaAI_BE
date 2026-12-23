package org.wonik.coreviaai_be.domain.system.admin.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.global.common.type.SystemRole;

import jakarta.servlet.http.Cookie;

/** NFR-11 AI 제안 승인률·수정률 집계: 제안 종류별 계산, 기간 경계, 권한. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAiProposalStatisticsApiIntegrationTest extends AdminApiTestSupport {

	private static final String URL = "/api/admin/ai-proposal-statistics";
	private static final String RANGE = URL + "?from=2020-01-01T00:00:00Z&to=2020-02-01T00:00:00Z";
	private static final Instant IN_RANGE = Instant.parse("2020-01-10T00:00:00Z");

	@Test
	@DisplayName("WBS 초안과 챗봇 제안의 승인률·수정률을 기간 안에서만 계산하고 실패는 제안 수에서 뺀다")
	void aggregatesDecisions() throws Exception {
		wbsDraft("ACCEPTED", IN_RANGE);
		wbsDraft("PARTIALLY_ACCEPTED", IN_RANGE);
		wbsDraft("DRAFT", IN_RANGE);
		wbsDraft("FAILED", IN_RANGE);
		wbsDraft("ACCEPTED", Instant.parse("2020-02-01T00:00:00Z"));
		assistantDecision("AI_ASSISTANT_ACTION_CONFIRMED");
		assistantDecision("AI_ASSISTANT_ACTION_REJECTED");

		getAs(adminCookie, RANGE)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.items[?(@.feature=='WBS_DRAFT')].proposed").value(3))
			.andExpect(jsonPath("$.response.items[?(@.feature=='WBS_DRAFT')].accepted").value(2))
			.andExpect(jsonPath("$.response.items[?(@.feature=='WBS_DRAFT')].undecided").value(1))
			.andExpect(jsonPath("$.response.items[?(@.feature=='WBS_DRAFT')].approvalRate").value(66.7))
			.andExpect(jsonPath("$.response.items[?(@.feature=='WBS_DRAFT')].modificationRate").value(50.0))
			.andExpect(jsonPath("$.response.items[?(@.feature=='ASSISTANT_NOTE')].rejected").value(1))
			.andExpect(jsonPath("$.response.items[?(@.feature=='ASSISTANT_NOTE')].approvalRate").value(50.0))
			.andExpect(jsonPath("$.response.total.proposed").value(5))
			.andExpect(jsonPath("$.response.total.accepted").value(3))
			.andExpect(jsonPath("$.response.total.approvalRate").value(60.0));
	}

	@Test
	@DisplayName("제안이 없으면 비율은 0이 아니라 빈 값이다")
	void emptyRatesAreNull() throws Exception {
		getAs(adminCookie, RANGE)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.items.length()").value(4))
			.andExpect(jsonPath("$.response.total.proposed").value(0))
			.andExpect(jsonPath("$.response.total.approvalRate").isEmpty())
			.andExpect(jsonPath("$.response.total.modificationRate").isEmpty());
	}

	@Test
	@DisplayName("시작이 끝보다 늦으면 400, 시스템 관리자가 아니면 거부한다")
	void rejectsInvalidRangeAndOtherRoles() throws Exception {
		getAs(adminCookie, URL + "?from=2020-02-01T00:00:00Z&to=2020-01-01T00:00:00Z")
			.andExpect(status().isBadRequest());
		saveUser("stat-user", "Us3r-pass!", SystemRole.USER, null);
		final Cookie user = loginOk("stat-user", "Us3r-pass!");
		getAs(user, URL).andExpect(status().is4xxClientError());
	}

	private void wbsDraft(final String status, final Instant createdAt) {
		jdbcTemplate.update("""
			insert into ai_drafts (feature, requested_by, status, created_at, updated_at)
			values ('WBS_DRAFT', ?, ?, ?, ?)
			""", adminId, status, Timestamp.from(createdAt), Timestamp.from(createdAt));
	}

	private void assistantDecision(final String action) {
		jdbcTemplate.update("insert into audit_logs (actor_user_id, action, target_type, target_id, occurred_at) values (?, ?, 'USER', ?, ?)",
			adminId, action, adminId, Timestamp.from(IN_RANGE));
	}
}
