package org.wonik.aiserver.domain.worklog.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest.Entry;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class WorklogSummaryResultValidatorTest {

	private static final LocalDate START = LocalDate.of(2026, 11, 23);
	private final WorklogSummaryResultValidator validator = new WorklogSummaryResultValidator();

	@ParameterizedTest
	@ValueSource(longs = {0L, 18L})
	void rejectsMissingOrUnknownEvidence(final long id) {
		final var request = new WorklogSummaryRequest(START, START, List.of(new Entry(17L, START, "Content")));
		final var evidence = id == 0L ? List.<Long>of() : List.of(id);
		final var result = new WorklogSummaryResult(
			List.of(new Item("Done", evidence)), List.of(), List.of(), List.of());
		assertThatThrownBy(() -> validator.validate(request, result)).isInstanceOfSatisfying(CustomException.class,
			ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
	}
}
