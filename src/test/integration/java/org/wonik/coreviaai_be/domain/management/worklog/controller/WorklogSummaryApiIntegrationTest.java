package org.wonik.coreviaai_be.domain.management.worklog.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryGenerator;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.management.worklog.service.WorklogService;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** FR-PSN-04 업무일지 AI 요약 HTTP 경계 검증. aiserver 호출(WorklogSummaryGenerator)만 가짜로 바꾼다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorklogSummaryApiIntegrationTest extends ProjectApiTestSupport {

	private static final String SUMMARY = "/api/me/worklogs/summary";

	@Autowired
	private WorklogService worklogs;

	@MockitoBean
	private WorklogSummaryGenerator generator;

	@Test
	void summarizesOwnEntriesInRangeAndReturnsDraftWithoutChangingWorklogs() throws Exception {
		final LocalDate from = LocalDate.of(2026, 11, 23);
		final LocalDate to = from.plusDays(3);
		worklogs.upsert(developer.getId(), from, "작업 A 완료", null);
		worklogs.upsert(developer.getId(), to, "승인 대기", null);
		worklogs.upsert(outsider.getId(), from.plusDays(1), "타인 업무일지", null);
		when(generator.generate(any(), any())).thenAnswer(call -> {
			final WorklogSummaryRequest request = call.getArgument(0);
			assertThat(request.entries()).extracting(WorklogSummaryRequest.Entry::date).containsExactly(from, to);
			return new WorklogSummaryResult(
				List.of(new Item("작업 A 완료", List.of(request.entries().get(0).id()))),
				List.of(),
				List.of(new Item("승인 대기", List.of(request.entries().get(1).id()))),
				List.of("검토 필요"));
		});

		final JsonNode response = readResponse(postJson(SUMMARY, loginAs(developer), body(
			"from", from.toString(), "to", to.toString())));

		final long draftId = response.get("aiDraftId").asLong();
		assertThat(draftId).isPositive();
		assertThat(response.get("completed").size()).isEqualTo(1);
		assertThat(response.get("completed").get(0).get("text").asString()).isEqualTo("작업 A 완료");
		assertThat(response.get("issues").get(0).get("text").asString()).isEqualTo("승인 대기");
		assertThat(response.get("sources").get(0).get("url").asString()).isEqualTo("/api/me/worklogs/" + from);
		assertThat(response.get("missingDates").size()).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("select feature from ai_drafts where id = ?", String.class, draftId))
			.isEqualTo("WORKLOG_SUMMARY");
		assertThat(worklogs.get(developer.getId(), from).content()).isEqualTo("작업 A 완료");
		assertThat(auditLogs(AuditAction.AI_WORKLOG_SUMMARY_REQUESTED)).hasSize(1);
	}

	@Test
	void rejectsRangeOf366DaysOrMoreAndReversedRange() throws Exception {
		final Cookie cookie = loginAs(developer);
		final LocalDate from = LocalDate.of(2026, 1, 1);

		expectBadRequest(postJson(SUMMARY, cookie, body("from", from.toString(), "to", from.plusDays(366).toString())));
		expectBadRequest(postJson(SUMMARY, cookie, body("from", from.toString(), "to", from.minusDays(1).toString())));
		verify(generator, never()).generate(any(), any());
	}

	@Test
	void returnsMissingDatesWithoutCallingAiWhenNothingIsRecorded() throws Exception {
		final LocalDate from = LocalDate.of(2026, 11, 23);

		final JsonNode response = readResponse(postJson(SUMMARY, loginAs(developer), body(
			"from", from.toString(), "to", from.plusDays(1).toString())));

		assertThat(response.get("aiDraftId").isNull()).isTrue();
		assertThat(response.get("completed").size()).isZero();
		assertThat(response.get("missingDates").size()).isEqualTo(2);
		verify(generator, never()).generate(any(), any());
	}

	@Test
	void aiFailureIsRecordedAsFailedDraftAndKeepsWorklog() throws Exception {
		final LocalDate date = LocalDate.of(2026, 11, 23);
		worklogs.upsert(developer.getId(), date, "승인 대기", null);
		when(generator.generate(any(), any())).thenThrow(new CustomException(ErrorCode.AI_TIMEOUT));

		expectError(postJson(SUMMARY, loginAs(developer), body("from", date.toString(), "to", date.toString())),
			ErrorCode.AI_TIMEOUT);

		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from ai_drafts where feature = 'WORKLOG_SUMMARY' and status = 'FAILED' and requested_by = ?",
			Integer.class, developer.getId())).isEqualTo(1);
		assertThat(worklogs.get(developer.getId(), date).content()).isEqualTo("승인 대기");
	}

	@Test
	void requiresLogin() throws Exception {
		expectError(postJson(SUMMARY, null, body("from", "2026-11-23", "to", "2026-11-23")), ErrorCode.UNAUTHORIZED);
	}

	private void expectBadRequest(final ResultActions actions) throws Exception {
		actions.andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));
	}
}
