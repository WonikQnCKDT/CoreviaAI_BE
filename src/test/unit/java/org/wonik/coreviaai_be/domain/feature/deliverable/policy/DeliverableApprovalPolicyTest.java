package org.wonik.coreviaai_be.domain.feature.deliverable.policy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class DeliverableApprovalPolicyTest {

	@Test
	@DisplayName("요청자는 승인 액터를 가져도 자신의 요청을 판정할 수 없다")
	void requesterCannotDecideOwnRequest() {
		assertThatThrownBy(() -> DeliverableApprovalPolicy.requireNotRequester(7L, 7L))
			.isInstanceOf(CustomException.class)
			.extracting(error -> ((CustomException) error).getErrorCode())
			.isEqualTo(ErrorCode.DELIVERABLE_APPROVAL_FORBIDDEN);
	}

	@Test
	@DisplayName("다른 사용자는 자기 승인 규칙에 걸리지 않는다")
	void anotherUserPasses() {
		assertThatCode(() -> DeliverableApprovalPolicy.requireNotRequester(8L, 7L))
			.doesNotThrowAnyException();
	}
}
