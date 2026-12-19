package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import jakarta.validation.constraints.Size;
import java.util.Set;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import tools.jackson.databind.JsonNode;

/** 노트 수정. null인 항목은 바꾸지 않는다. folderId로 다른 폴더에 옮긴다. */
public record UpdateNoteRequest(
	@Size(max = 200, message = "노트 제목은 200자 이하로 입력해 주세요")
	String title,

	@Size(max = 50000, message = "노트 본문은 50,000자 이하로 입력해 주세요")
	String content,

	Long folderId,
	@Size(max = 1) Set<@jakarta.validation.constraints.NotNull NoteTag> tags,
	JsonNode calendarDate
) {
	public boolean calendarDateProvided() {
		return calendarDate != null;
	}

	public LocalDate calendarDateValue() {
		if (calendarDate == null || calendarDate.isNull()) {
			return null;
		}
		if (!calendarDate.isString()) {
			throw new CustomException(ErrorCode.NOTE_CALENDAR_DATE_INVALID);
		}
		try {
			return LocalDate.parse(calendarDate.asString());
		} catch (final DateTimeParseException e) {
			throw new CustomException(ErrorCode.NOTE_CALENDAR_DATE_INVALID, e);
		}
	}
}
