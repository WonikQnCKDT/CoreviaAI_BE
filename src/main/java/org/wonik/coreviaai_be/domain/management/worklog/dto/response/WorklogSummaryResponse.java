package org.wonik.coreviaai_be.domain.management.worklog.dto.response;

import java.time.LocalDate;
import java.util.List;

import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.coreviaai_be.domain.management.worklog.service.WorklogSummaryService;

/**
 * 업무일지 AI 요약 결과(AI 초안). 저장된 업무 데이터가 아니며, aiDraftId는 ai_drafts의 DRAFT 초안 ID다.
 * 입력 업무일지가 없으면 aiDraftId와 요약 항목은 비고 missingDates·insufficientDates만 채운다.
 */
public record WorklogSummaryResponse(
	Long aiDraftId,
	List<ItemResponse> completed,
	List<ItemResponse> inProgress,
	List<ItemResponse> issues,
	List<String> warnings,
	List<SourceResponse> sources,
	List<LocalDate> missingDates,
	List<LocalDate> insufficientDates
) {

	public static WorklogSummaryResponse from(final WorklogSummaryService.Outcome outcome) {
		if (outcome.draft().isEmpty()) {
			return new WorklogSummaryResponse(null, List.of(), List.of(), List.of(), List.of(), List.of(),
				outcome.missingDates(), outcome.insufficientDates());
		}
		final WorklogSummaryService.Draft draft = outcome.draft().get();
		final WorklogSummaryResult summary = draft.output().summary();
		return new WorklogSummaryResponse(
			draft.id(),
			toItems(summary.completed()),
			toItems(summary.inProgress()),
			toItems(summary.issues()),
			summary.warnings(),
			draft.output().sources().stream()
				.map(source -> new SourceResponse(source.worklogId(), source.date(), source.url())).toList(),
			outcome.missingDates(),
			outcome.insufficientDates());
	}

	private static List<ItemResponse> toItems(final List<WorklogSummaryResult.Item> items) {
		return items.stream().map(item -> new ItemResponse(item.text(), item.sourceWorklogIds())).toList();
	}

	public record ItemResponse(String text, List<Long> sourceWorklogIds) {
	}

	public record SourceResponse(Long worklogId, LocalDate date, String url) {
	}
}
