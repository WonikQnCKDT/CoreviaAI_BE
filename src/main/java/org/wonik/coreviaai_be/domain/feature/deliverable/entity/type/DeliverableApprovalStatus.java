package org.wonik.coreviaai_be.domain.feature.deliverable.entity.type;

/** 산출물 승인 요청 상태. 대기 중일 때만 개인 TODO에 보인다. */
public enum DeliverableApprovalStatus {
	PENDING,
	APPROVED,
	REJECTED,
	CANCELLED
}
