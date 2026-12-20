package org.wonik.coreviaai_be.domain.feature.note.entity.type;

/** 템플릿 종류. 기술 문서 템플릿은 SCRUM-194 명세에서 제외했다. */
public enum NoteTemplateKind {
	CUSTOM,
	BLANK,
	WORKLOG,
	MEETING,
	WEEKLY_REPORT,
	PROGRESS_REPORT
}
