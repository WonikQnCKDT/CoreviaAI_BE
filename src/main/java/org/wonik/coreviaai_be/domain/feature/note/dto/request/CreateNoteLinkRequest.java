package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteLinkTargetType;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateNoteLinkRequest(
	@NotNull(message = "연결 종류를 선택해 주세요")
	NoteLinkTargetType targetType,

	@NotNull(message = "연결할 대상을 선택해 주세요")
	@Positive
	Long targetId
) {
}
