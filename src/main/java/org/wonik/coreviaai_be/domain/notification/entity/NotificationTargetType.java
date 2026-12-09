package org.wonik.coreviaai_be.domain.notification.entity;

/** 알림에서 이동할 대상 종류(notifications.target_type). */
public enum NotificationTargetType {
	TASK,
	PROJECT,
	/** 회의 액션아이템. notifications.target_type에는 CHECK가 없다(V27). */
	ACTION_ITEM
}
