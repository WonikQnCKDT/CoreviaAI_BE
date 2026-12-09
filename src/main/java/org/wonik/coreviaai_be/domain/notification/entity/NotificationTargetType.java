package org.wonik.coreviaai_be.domain.notification.entity;

/** 알림에서 이동할 대상 종류(notifications.target_type). */
public enum NotificationTargetType {
	TASK,
	PROJECT,
	/** 산출물(deliverables.id). notifications.target_type에는 DB CHECK가 없다. */
	DELIVERABLE
}
