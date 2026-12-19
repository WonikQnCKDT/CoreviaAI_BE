package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;

/** 개인 노트 생성. calendarDate는 선택이며 한국 달력 날짜다. */
public record CreatePersonalNoteRequest(
	@NotNull(message = "요청 ID를 확인해 주세요") UUID requestId,
	Long folderId,

	@NotBlank(message = "노트 제목을 입력해 주세요")
	@Size(max = 200, message = "노트 제목은 200자 이하로 입력해 주세요")
	String title,

	@Size(max = 50000, message = "노트 본문은 50,000자 이하로 입력해 주세요")
	String content,

	LocalDate calendarDate,
	NoteTag tag
) {
	public CreatePersonalNoteRequest(UUID requestId, Long folderId, String title, String content, LocalDate calendarDate) {
		this(requestId, folderId, title, content, calendarDate, null);
	}
}
