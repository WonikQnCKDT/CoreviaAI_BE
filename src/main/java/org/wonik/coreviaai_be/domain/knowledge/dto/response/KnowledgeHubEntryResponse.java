package org.wonik.coreviaai_be.domain.knowledge.dto.response;

import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;

public record KnowledgeHubEntryResponse(
	Long registrationId,
	Long noteId,
	Long versionId,
	int versionNo,
	String title,
	String content
) {

	public static KnowledgeHubEntryResponse from(final KnowledgeHubEntryView view) {
		return new KnowledgeHubEntryResponse(view.registrationId(), view.noteId(), view.versionId(),
			view.versionNo(), view.title(), view.content());
	}
}
