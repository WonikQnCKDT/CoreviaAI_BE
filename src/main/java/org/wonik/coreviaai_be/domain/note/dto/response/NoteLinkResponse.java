package org.wonik.coreviaai_be.domain.note.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.note.entity.NoteLink;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteLinkTargetType;

/** 연결 응답. 대상의 제목 등은 내려주지 않아 연결 상태 외의 정보가 새지 않는다. */
public record NoteLinkResponse(
	Long id,
	NoteLinkTargetType targetType,
	Long targetId,
	Instant createdAt
) {

	public static NoteLinkResponse from(final NoteLink link) {
		return new NoteLinkResponse(link.getId(), link.getTargetType(), link.getTargetId(), link.getCreatedAt());
	}
}
