package org.wonik.coreviaai_be.domain.feature.note.service.result;

/** 노트 내보내기 결과. fileName은 제목 기반이며 Markdown 본문을 담는다. */
public record NoteExportResult(String fileName, String markdown) {
}
