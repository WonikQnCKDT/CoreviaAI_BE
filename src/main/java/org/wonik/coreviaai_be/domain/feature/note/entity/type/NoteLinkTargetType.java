package org.wonik.coreviaai_be.domain.feature.note.entity.type;

/** 노트가 연결할 수 있는 대상(FR-PSN-05 업무·일정 링크). */
public enum NoteLinkTargetType {
	TASK,
	PERSONAL_EVENT,
	MILESTONE,
	MEETING,
	BOARD_POST,
	KNOWLEDGE
}
