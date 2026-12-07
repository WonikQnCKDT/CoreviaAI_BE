package org.wonik.aiserver.domain.worklog.policy;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

@Component
public class WorklogSummaryResultValidator {

	public void validate(final WorklogSummaryRequest request, final WorklogSummaryResult result) {
		final Set<Long> allowedIds = request.entries().stream().map(WorklogSummaryRequest.Entry::id)
			.collect(Collectors.toSet());
		if (result == null || result.warnings() == null
			|| result.warnings().stream().anyMatch(WorklogSummaryResultValidator::blank)) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		validateItems(result.completed(), allowedIds);
		validateItems(result.inProgress(), allowedIds);
		validateItems(result.issues(), allowedIds);
	}

	private static void validateItems(final List<Item> items, final Set<Long> allowedIds) {
		if (items == null) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		for (final Item item : items) {
			if (item == null || blank(item.text()) || item.sourceWorklogIds() == null
				|| item.sourceWorklogIds().isEmpty()
				|| item.sourceWorklogIds().stream().anyMatch(id -> id == null || !allowedIds.contains(id))) {
				throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
			}
		}
	}

	private static boolean blank(final String value) {
		return value == null || value.isBlank();
	}
}
