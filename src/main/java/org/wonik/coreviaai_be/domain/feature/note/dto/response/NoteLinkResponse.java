package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.feature.note.entity.NoteLink;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteLinkTargetType;

/** 연결 응답. 지식 허브 출처는 가져온 시점의 제목·버전 스냅샷을 함께 보낸다. */
public record NoteLinkResponse(
	Long id,
	NoteLinkTargetType targetType,
	Long targetId,
	Instant createdAt,
	String sourceTitle,
	Long sourceVersionId,
	Integer sourceVersionNo
) {

	public static NoteLinkResponse from(final NoteLink link) {
		return new NoteLinkResponse(link.getId(), link.getTargetType(), link.getTargetId(), link.getCreatedAt(),
			link.getSourceTitle(), link.getSourceVersionId(), link.getSourceVersionNo());
	}
}
