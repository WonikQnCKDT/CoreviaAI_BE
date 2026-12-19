package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;

/** 노트 생성. folderId를 빼면 수신함에 둔다. 본문은 최대 50,000자. */
public record CreateNoteRequest(
	@NotNull(message = "요청 ID를 확인해 주세요") UUID requestId,
	Long folderId,

	@NotBlank(message = "노트 제목을 입력해 주세요")
	@Size(max = 200, message = "노트 제목은 200자 이하로 입력해 주세요")
	String title,

	@Size(max = 50000, message = "노트 본문은 50,000자 이하로 입력해 주세요")
	String content,
	NoteTag tag
) {
	public CreateNoteRequest(UUID requestId, Long folderId, String title, String content) {
		this(requestId, folderId, title, content, null);
	}
}
