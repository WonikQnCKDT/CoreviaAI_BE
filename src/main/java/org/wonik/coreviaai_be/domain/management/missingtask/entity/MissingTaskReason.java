package org.wonik.coreviaai_be.domain.management.missingtask.entity;

/** 누락 의심 사유(FR-TSK-11). 화면은 이 코드로 이유를 보여주고 이동한다. */
public enum MissingTaskReason {
	ACTION_ITEM_UNREGISTERED,
	MISSING_ASSIGNEE_OR_DUE,
	OVERDUE,
	STALE_IN_PROGRESS
}
