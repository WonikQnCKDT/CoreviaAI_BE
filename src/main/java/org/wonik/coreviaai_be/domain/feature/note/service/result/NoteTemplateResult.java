package org.wonik.coreviaai_be.domain.feature.note.service.result;

import java.time.Instant;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.note.entity.NoteTemplate;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateKind;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateScope;

/** 노트 템플릿 생성 결과. 멱등 재전송에 최초 응답을 저장하므로 엔티티를 담지 않는다. */
public record NoteTemplateResult(
	Long id,
	NoteTemplateScope scope,
	Long projectId,
	NoteTemplateKind kind,
	String name,
	String content,
	Instant updatedAt,
	Set<NoteTag> tags
) {

	public static NoteTemplateResult from(final NoteTemplate template) {
		final Set<NoteTag> tags = template.getTags() == null ? Set.of() : Set.copyOf(template.getTags());
		return new NoteTemplateResult(template.getId(), template.getScope(), template.getProjectId(),
			template.getKind(), template.getName(), template.getContent(), template.getUpdatedAt(), tags);
	}
}
