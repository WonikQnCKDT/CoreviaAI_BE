package org.wonik.coreviaai_be.domain.management.worklog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.ai.aidraft.service.AiDraftRecorder;
import org.wonik.coreviaai_be.domain.management.worklog.client.WorklogSummaryAiClient;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.springframework.transaction.support.TransactionTemplate;

class WorklogSummaryServiceTest {

	private static final LocalDate START = LocalDate.of(2026, 11, 23);
	private static final AuditActor ACTOR = new AuditActor(12L, null);

	private final WorklogRepository repository = mock(WorklogRepository.class);
	private final WorklogSummaryAiClient ai = mock(WorklogSummaryAiClient.class);
	private final AiDraftRecorder recorder = mock(AiDraftRecorder.class);
	private final WorklogSummaryService service = new WorklogSummaryService(repository, ai, recorder,
		mock(AuditLogger.class), mock(TransactionTemplate.class), Clock.systemUTC());

	@Test
	void arbitraryRangeIncludesBothEndsAndDistinguishesBlankFromMissing() {
		final LocalDate end = START.plusDays(3);
		when(repository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(12L, START, end))
			.thenReturn(List.of(Worklog.create(12L, START, null), Worklog.create(12L, end, " ")));

		final var outcome = service.generate(ACTOR, START, end);

		assertThat(outcome.draft()).isEmpty();
		assertThat(outcome.missingDates()).containsExactly(START.plusDays(1), START.plusDays(2));
		assertThat(outcome.insufficientDates()).containsExactly(START, end);
		verifyNoInteractions(ai, recorder);
	}

	@Test
	void sameDayWithoutEntriesReturnsMissingDate() {
		final var outcome = service.generate(ACTOR, START, START);

		assertThat(outcome.draft()).isEmpty();
		assertThat(outcome.missingDates()).containsExactly(START);
		assertThat(outcome.insufficientDates()).isEmpty();
		verifyNoInteractions(ai, recorder);
	}

	@Test
	void reversedRangeIsRejectedBeforeReading() {
		assertThatThrownBy(() -> service.generate(ACTOR, START, START.minusDays(1)))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_QUERY_RANGE));
		verifyNoInteractions(repository, ai, recorder);
	}
}
