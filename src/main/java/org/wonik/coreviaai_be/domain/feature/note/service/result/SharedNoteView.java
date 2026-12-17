package org.wonik.coreviaai_be.domain.feature.note.service.result;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;

/** 나에게 공유된 노트 목록 한 줄. 공유한 사람 이름만 붙인다(이메일·권한 정보는 싣지 않는다). */
public record SharedNoteView(Note note, String ownerName) {
}
