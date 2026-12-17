package org.wonik.coreviaai_be.domain.management.worklog.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryGenerator;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.management.worklog.service.WorklogService;
import org.wonik.coreviaai_be.domain.management.worklog.service.WorklogSummaryService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorklogSummaryIntegrationTest extends ProjectApiTestSupport {

	@Autowired
	private WorklogService worklogs;

	@Autowired
	private WorklogSummaryService summaries;

	@MockitoBean
	private WorklogSummaryGenerator generator;

	@Test
	void summarizesOnlyOwnedEntriesInArbitraryInclusiveRange() {
		final LocalDate from = LocalDate.of(2026, 11, 23);
		final LocalDate to = from.plusDays(3);
		worklogs.upsert(developer.getId(), from, "Test result 9/10. Contact: tester@example.test", null);
		worklogs.upsert(developer.getId(), to, "Release approval pending", null);
		worklogs.upsert(outsider.getId(), from.plusDays(1), "private", null);
		when(generator.generate(any(), any())).thenAnswer(call -> {
			final WorklogSummaryRequest request = call.getArgument(0);
			assertThat(request.entries()).extracting(WorklogSummaryRequest.Entry::date).containsExactly(from, to);
			assertThat(request.entries().get(0).markdown()).contains("9/10", "****").doesNotContain("tester@example.test");
			return new WorklogSummaryResult(List.of(), List.of(new Item("Test result 9/10",
				List.of(request.entries().get(0).id()))), List.of(new Item("Release approval pending",
				List.of(request.entries().get(1).id()))), List.of());
		});

		final var outcome = summaries.generate(new AuditActor(developer.getId(), null), from, to);
		final var draft = outcome.draft().orElseThrow();
		assertThat(draft.status()).isEqualTo("AI_DRAFT");
		assertThat(outcome.missingDates()).containsExactly(from.plusDays(1), from.plusDays(2));
		assertThat(draft.output().sources()).extracting(WorklogSummaryService.Source::url)
			.containsExactly("/api/me/worklogs/" + from, "/api/me/worklogs/" + to);
		assertThat(jdbcTemplate.queryForObject("select feature from ai_drafts where id = ?", String.class, draft.id()))
			.isEqualTo("WORKLOG_SUMMARY");
	}

	@Test
	void rejectsUnknownSourceAndPreservesWorklog() {
		final LocalDate date = LocalDate.of(2026, 11, 23);
		worklogs.upsert(developer.getId(), date, "Approval pending", null);
		when(generator.generate(any(), any())).thenReturn(new WorklogSummaryResult(
			List.of(new Item("Completed", List.of(-1L))), List.of(), List.of(), List.of()));

		assertThatThrownBy(() -> summaries.generate(new AuditActor(developer.getId(), null), date, date))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
		assertThat(worklogs.get(developer.getId(), date).content()).isEqualTo("Approval pending");
	}
}
