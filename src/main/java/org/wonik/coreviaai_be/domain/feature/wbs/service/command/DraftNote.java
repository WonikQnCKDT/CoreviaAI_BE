package org.wonik.coreviaai_be.domain.feature.wbs.service.command;

/**
 * 초안 생성에 넘길 노트. 요청자가 열람할 수 있는 노트만 만든다. 본문이 길면 잘라서 담고 truncated로 알린다.
 */
public record DraftNote(Long noteId, String title, String content, boolean truncated) {
}
