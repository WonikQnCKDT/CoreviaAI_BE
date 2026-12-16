package org.wonik.coreviaai_be.domain.feature.note.dto.response;

import java.time.Instant;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.note.entity.NoteTemplate;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateKind;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateScope;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteTemplateResult;

public record NoteTemplateResponse(
	Long id,
	NoteTemplateScope scope,
	Long projectId,
	NoteTemplateKind kind,
	String name,
	String content,
	Instant updatedAt,
	Set<NoteTag> tags
) {

	public static NoteTemplateResponse from(final NoteTemplateResult result) {
		return new NoteTemplateResponse(result.id(), result.scope(), result.projectId(), result.kind(),
			result.name(), result.content(), result.updatedAt(), result.tags());
	}

	public static NoteTemplateResponse from(final NoteTemplate template) {
		return new NoteTemplateResponse(template.getId(), template.getScope(), template.getProjectId(),
			template.getKind(), template.getName(), template.getContent(), template.getUpdatedAt(), template.getTags());
	}
}
