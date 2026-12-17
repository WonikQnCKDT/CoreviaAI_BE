package org.wonik.coreviaai_be.domain.management.worklog.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.type.AiDraftFeature;
import org.wonik.coreviaai_be.domain.ai.aidraft.service.AiDraftRecorder;
import org.wonik.coreviaai_be.domain.management.worklog.client.WorklogSummaryAiClient;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WorklogSummaryService {

	private static final Duration TIME_BUDGET = Duration.ofSeconds(30);

	private final WorklogRepository repository;
	private final WorklogSummaryAiClient aiClient;
	private final AiDraftRecorder recorder;
	private final AuditLogger auditLogger;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	/** The caller supplies an actor resolved from the authenticated request. */
	public Outcome generate(final AuditActor actor, final LocalDate from, final LocalDate to) {
		if (actor == null || actor.userId() == null) {
			throw new CustomException(ErrorCode.UNAUTHORIZED);
		}
		if (from == null || to == null || from.isAfter(to) || from.getYear() < 1 || to.getYear() > 9999) {
			throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
		}

		final Instant started = clock.instant();
		final List<Worklog> logs = repository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(actor.userId(), from, to);
		final var recordedDates = logs.stream().map(Worklog::getLogDate).collect(Collectors.toSet());
		final List<LocalDate> missingDates = Stream.iterate(from, date -> date.plusDays(1))
			.limit(ChronoUnit.DAYS.between(from, to) + 1).filter(date -> !recordedDates.contains(date)).toList();
		final List<LocalDate> insufficientDates = logs.stream().filter(log -> !hasContent(log))
			.map(Worklog::getLogDate).toList();
		final List<Worklog> input = logs.stream().filter(WorklogSummaryService::hasContent).toList();
		if (input.isEmpty()) {
			return new Outcome(Optional.empty(), missingDates, insufficientDates);
		}
		final Map<Long, Worklog> byId = input.stream().collect(Collectors.toMap(Worklog::getId, Function.identity()));

		final WorklogSummaryResult summary;
		try {
			summary = aiClient.generate(from, to, input, remaining(started));
			remaining(started);
		} catch (final CustomException failure) {
			save(actor, null, Duration.between(started, clock.instant()), failure.getErrorCode().name());
			throw failure;
		}

		final List<Source> sources = Stream.of(summary.completed(), summary.inProgress(), summary.issues())
			.flatMap(List::stream).flatMap(item -> item.sourceWorklogIds().stream()).distinct()
			.map(byId::get).map(log -> new Source(log.getId(), log.getLogDate(),
				"/api/me/worklogs/" + log.getLogDate())).toList();
		final Output output = new Output(from, to, summary, sources, missingDates, insufficientDates);
		final Long draftId = save(actor, output, Duration.between(started, clock.instant()), "SUCCESS");
		return new Outcome(Optional.of(new Draft(draftId, "AI_DRAFT", output)), missingDates, insufficientDates);
	}

	private Long save(final AuditActor actor, final Output output, final Duration elapsed, final String outcome) {
		return transactionTemplate.execute(status -> {
			final Long draftId = output == null
				? recorder.recordFailure(AiDraftFeature.WORKLOG_SUMMARY, null, actor.userId(), elapsed)
				: recorder.recordDraft(AiDraftFeature.WORKLOG_SUMMARY, null, actor.userId(), output, elapsed);
			auditLogger.record(actor, AuditAction.AI_WORKLOG_SUMMARY_REQUESTED, AuditTargetType.USER, actor.userId(),
				AuditChanges.create().value("aiDraftId", draftId).value("outcome", outcome)
					.value("latencyMs", elapsed.toMillis()));
			return draftId;
		});
	}

	private Duration remaining(final Instant started) {
		final Duration remaining = TIME_BUDGET.minus(Duration.between(started, clock.instant()));
		if (remaining.isZero() || remaining.isNegative()) {
			throw new CustomException(ErrorCode.AI_TIMEOUT);
		}
		return remaining;
	}

	private static boolean hasContent(final Worklog log) {
		return log.getContent() != null && !log.getContent().isBlank();
	}

	public record Outcome(Optional<Draft> draft, List<LocalDate> missingDates, List<LocalDate> insufficientDates) { }

	public record Draft(Long id, String status, Output output) { }

	public record Output(LocalDate from, LocalDate to, WorklogSummaryResult summary, List<Source> sources,
		List<LocalDate> missingDates, List<LocalDate> insufficientDates) { }

	public record Source(Long worklogId, LocalDate date, String url) { }
}
