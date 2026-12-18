package org.wonik.coreviaai_be.domain.feature.note.service.result;

import org.wonik.coreviaai_be.domain.feature.note.entity.NoteShare;

/** 공유 한 건과 화면에 보일 대상 이름. 대상이 사라졌으면 이름은 null이다. */
public record NoteShareView(NoteShare share, String targetName) {
}
