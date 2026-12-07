package org.wonik.coreviaai_be.domain.note.dto.request;

import jakarta.validation.constraints.Size;
import java.util.Set;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteTag;

/** 노트 수정. null인 항목은 바꾸지 않는다. folderId로 다른 폴더에 옮긴다. */
public record UpdateNoteRequest(
	@Size(max = 200, message = "노트 제목은 200자 이하로 입력해 주세요")
	String title,

	@Size(max = 50000, message = "노트 본문은 50,000자 이하로 입력해 주세요")
	String content,

	Long folderId,
	Set<NoteTag> tags
) {
}
