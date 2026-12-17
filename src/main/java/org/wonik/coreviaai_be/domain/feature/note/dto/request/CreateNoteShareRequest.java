package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 공유 추가. USER면 사용자 ID, PROJECT면 프로젝트 ID를 targetId로 보낸다. */
public record CreateNoteShareRequest(
	@NotNull(message = "공유 대상 종류를 선택해 주세요")
	NoteShareType shareType,

	@NotNull(message = "공유할 대상을 선택해 주세요")
	@Positive
	Long targetId
) {
}
