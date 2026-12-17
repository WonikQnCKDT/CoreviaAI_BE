package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.note.service.result.SharedNoteView;

/** 나에게 공유된 노트 목록 한 줄. 본문은 상세 조회에서만 준다. */
public record SharedNoteSummaryResponse(
	Long id,
	String title,
	String ownerName,
	Instant updatedAt
) {

	public static SharedNoteSummaryResponse from(final SharedNoteView view) {
		return new SharedNoteSummaryResponse(view.note().getId(), view.note().getTitle(), view.ownerName(),
			view.note().getUpdatedAt());
	}
}
