package org.wonik.coreviaai_be.domain.management.worklog.client;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryGenerator;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.masking.SensitiveValueMasker;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class WorklogSummaryAiClient {

	private final WorklogSummaryGenerator generator;

	public WorklogSummaryResult generate(final LocalDate from, final LocalDate to, final List<Worklog> logs,
		final Duration remaining) {
		final var entries = logs.stream()
			.map(log -> new WorklogSummaryRequest.Entry(log.getId(), log.getLogDate(),
				SensitiveValueMasker.mask(log.getContent())))
			.toList();
		final Set<Long> allowedIds = entries.stream().map(WorklogSummaryRequest.Entry::id).collect(Collectors.toSet());
		final var result = generator.generate(new WorklogSummaryRequest(from, to, entries), remaining);
		if (result == null || result.warnings() == null) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		return new WorklogSummaryResult(validate(result.completed(), allowedIds),
			validate(result.inProgress(), allowedIds), validate(result.issues(), allowedIds),
			result.warnings().stream().map(WorklogSummaryAiClient::validateText).toList());
	}

	private static List<Item> validate(final List<Item> items, final Set<Long> allowedIds) {
		if (items == null) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		return items.stream().map(item -> {
			if (item == null || item.sourceWorklogIds() == null || item.sourceWorklogIds().isEmpty()
				|| item.sourceWorklogIds().stream().anyMatch(id -> id == null || !allowedIds.contains(id))) {
				throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
			}
			return new Item(validateText(item.text()), List.copyOf(item.sourceWorklogIds()));
		}).toList();
	}

	private static String validateText(final String text) {
		if (text == null || text.isBlank() || text.length() > Worklog.CONTENT_MAX_LENGTH) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		return SensitiveValueMasker.mask(text);
	}
}
