package org.wonik.coreviaai_be.domain.feature.issue.policy;

import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 이슈 상태 전이(FR-ISS-02). 등록→확인→조치→검증→종결, 종결에서만 재오픈 후 확인으로 돌아간다. */
public final class IssueWorkflow {

	private IssueWorkflow() {
	}

	public static void requireTransition(final IssueStatus from, final IssueStatus to) {
		final boolean allowed = switch (from) {
			case REGISTERED -> to == IssueStatus.CONFIRMED;
			case CONFIRMED -> to == IssueStatus.RESOLVING;
			case RESOLVING -> to == IssueStatus.VERIFYING;
			case VERIFYING -> to == IssueStatus.CLOSED;
			case CLOSED -> to == IssueStatus.REOPENED;
			case REOPENED -> to == IssueStatus.CONFIRMED;
		};
		if (!allowed) {
			throw new CustomException(ErrorCode.ISSUE_STATUS_INVALID);
		}
	}

	public static boolean isDefectClose(final IssueType type, final IssueStatus from, final IssueStatus to) {
		return type == IssueType.DEFECT && from == IssueStatus.VERIFYING && to == IssueStatus.CLOSED;
	}
}
