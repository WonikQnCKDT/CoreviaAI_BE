package org.wonik.coreviaai_be.domain.note.dto.response;

import java.time.Instant;

import org.wonik.coreviaai_be.domain.note.entity.NoteTemplate;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteTemplateKind;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteTemplateScope;

public record NoteTemplateResponse(
	Long id,
	NoteTemplateScope scope,
	Long projectId,
	NoteTemplateKind kind,
	String name,
	String content,
	Instant updatedAt
) {

	public static NoteTemplateResponse from(final NoteTemplate template) {
		return new NoteTemplateResponse(template.getId(), template.getScope(), template.getProjectId(),
			template.getKind(), template.getName(), template.getContent(), template.getUpdatedAt());
	}
}
