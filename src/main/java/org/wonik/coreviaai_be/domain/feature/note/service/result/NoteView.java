package org.wonik.coreviaai_be.domain.feature.note.service.result;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;

/** 노트 조회 결과. readOnly가 true면 공유받은 사람이 보는 것이므로 수정 화면을 열면 안 된다. */
public record NoteView(Note note, boolean readOnly) {
}
