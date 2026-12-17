package org.wonik.coreviaai_be.domain.feature.issue.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class IssueWorkflowTest {

	@Test
	void allowsOnlyTheDefinedOrderAndReopen() {
		IssueWorkflow.requireTransition(IssueStatus.REGISTERED, IssueStatus.CONFIRMED);
		IssueWorkflow.requireTransition(IssueStatus.CONFIRMED, IssueStatus.RESOLVING);
		IssueWorkflow.requireTransition(IssueStatus.RESOLVING, IssueStatus.VERIFYING);
		IssueWorkflow.requireTransition(IssueStatus.VERIFYING, IssueStatus.CLOSED);
		IssueWorkflow.requireTransition(IssueStatus.CLOSED, IssueStatus.REOPENED);
		IssueWorkflow.requireTransition(IssueStatus.REOPENED, IssueStatus.CONFIRMED);
		assertThat(IssueWorkflow.isDefectClose(IssueType.DEFECT, IssueStatus.VERIFYING, IssueStatus.CLOSED)).isTrue();
		assertThat(IssueWorkflow.isDefectClose(IssueType.GENERAL, IssueStatus.VERIFYING, IssueStatus.CLOSED)).isFalse();
	}

	@Test
	void rejectsSkippedAndBackwardMoves() {
		assertThatThrownBy(() -> IssueWorkflow.requireTransition(IssueStatus.REGISTERED, IssueStatus.CLOSED))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.ISSUE_STATUS_INVALID));
		assertThatThrownBy(() -> IssueWorkflow.requireTransition(IssueStatus.CONFIRMED, IssueStatus.REGISTERED))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.ISSUE_STATUS_INVALID));
	}
}
