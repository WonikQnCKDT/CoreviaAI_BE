package org.wonik.coreviaai_be.domain.feature.issue.policy;

import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 이슈 본문 경계. 결함은 재현 절차와 환경이 있어야 한다. */
public final class IssueContent {

	public static final int TITLE_MAX = 200;
	public static final int TEXT_MAX = 4000;
	public static final int ENVIRONMENT_MAX = 500;

	private IssueContent() {
	}

	public static String title(final String value) {
		return required(value, TITLE_MAX);
	}

	public static String optional(final String value, final int max) {
		if (value == null) {
			return null;
		}
		final String normalized = value.strip();
		if (normalized.isEmpty()) {
			return null;
		}
		if (normalized.codePointCount(0, normalized.length()) > max) {
			throw new CustomException(ErrorCode.INVALID_ISSUE);
		}
		return normalized;
	}

	public static String defectSteps(final IssueType type, final String steps) {
		final String normalized = optional(steps, TEXT_MAX);
		if (type == IssueType.DEFECT && normalized == null) {
			throw new CustomException(ErrorCode.ISSUE_DEFECT_DETAIL_REQUIRED);
		}
		return normalized;
	}

	public static String defectEnvironment(final IssueType type, final String environment) {
		final String normalized = optional(environment, ENVIRONMENT_MAX);
		if (type == IssueType.DEFECT && normalized == null) {
			throw new CustomException(ErrorCode.ISSUE_DEFECT_DETAIL_REQUIRED);
		}
		return normalized;
	}

	public static String comment(final String value) {
		return optional(value, 1000);
	}

	private static String required(final String value, final int max) {
		if (value == null) {
			throw new CustomException(ErrorCode.INVALID_ISSUE);
		}
		final String normalized = value.strip();
		if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > max) {
			throw new CustomException(ErrorCode.INVALID_ISSUE);
		}
		return normalized;
	}
}
