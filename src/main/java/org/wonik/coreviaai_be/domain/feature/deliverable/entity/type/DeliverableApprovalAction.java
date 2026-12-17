package org.wonik.coreviaai_be.domain.feature.deliverable.entity.type;

/** 승인 이력에 남기는 행위. 요청 행 자체는 별도 상태다. */
public enum DeliverableApprovalAction {
	APPROVE,
	REJECT,
	CANCEL
}
