package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteShareView;

/** 공유 한 건. 대상 이름 외에는 내리지 않는다. */
public record NoteShareResponse(
	Long id,
	NoteShareType shareType,
	Long targetId,
	String targetName,
	Instant createdAt
) {

	public static NoteShareResponse from(final NoteShareView view) {
		return new NoteShareResponse(view.share().getId(), view.share().getShareType(), view.share().getTargetId(),
			view.targetName(), view.share().getCreatedAt());
	}
}
