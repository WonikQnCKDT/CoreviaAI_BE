package org.wonik.coreviaai_be.domain.knowledge.dto.response;

import org.wonik.coreviaai_be.domain.feature.note.entity.Note;

/** 원본 검토 API에는 승인 판단에 필요한 본문만 반환한다. 개인 폴더 정보는 노출하지 않는다. */
public record KnowledgeHubReviewNoteResponse(Long id, String title, String content) {

	public static KnowledgeHubReviewNoteResponse from(final Note note) {
		return new KnowledgeHubReviewNoteResponse(note.getId(), note.getTitle(), note.getContent());
	}
}
