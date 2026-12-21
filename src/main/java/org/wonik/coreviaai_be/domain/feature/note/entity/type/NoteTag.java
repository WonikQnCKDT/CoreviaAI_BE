package org.wonik.coreviaai_be.domain.feature.note.entity.type;

import java.util.Set;

/** MVP에서 사용할 수 있는 고정 노트 태그. 태그 관리 API는 제공하지 않는다. */
public enum NoteTag {
	WORKLOG,
	MEETING,
	WEEKLY_REPORT,
	PROGRESS_REPORT;

	public static Set<NoteTag> forTemplateKind(final NoteTemplateKind kind) {
		return switch (kind) {
			case WORKLOG -> Set.of(WORKLOG);
			case MEETING -> Set.of(MEETING);
			case WEEKLY_REPORT -> Set.of(WEEKLY_REPORT);
			case PROGRESS_REPORT -> Set.of(PROGRESS_REPORT);
			case CUSTOM, BLANK -> Set.of();
		};
	}
}
