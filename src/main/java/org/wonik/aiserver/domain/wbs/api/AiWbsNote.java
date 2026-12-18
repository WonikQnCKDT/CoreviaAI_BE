package org.wonik.aiserver.domain.wbs.api;

/**
 * WBS 초안 요청에 첨부된 노트(02. AI 생성 API). BE가 요청자의 열람 권한을 확인한 본문만 담는다.
 * 본문을 잘랐으면 truncated가 true다.
 */
public record AiWbsNote(Long noteId, String title, String content, boolean truncated) {
}
