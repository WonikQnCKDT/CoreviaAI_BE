package org.wonik.coreviaai_be.domain.feature.deliverable.policy;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 산출물 승인 자기 승인 금지(FR-DOC-05). 승인 액터를 가진 요청자도 자신의 요청은 판정할 수 없다.
 */
public final class DeliverableApprovalPolicy {

	private DeliverableApprovalPolicy() {
	}

	public static void requireNotRequester(final Long actorUserId, final Long requesterUserId) {
		if (actorUserId != null && actorUserId.equals(requesterUserId)) {
			throw new CustomException(ErrorCode.DELIVERABLE_APPROVAL_FORBIDDEN);
		}
	}
}
