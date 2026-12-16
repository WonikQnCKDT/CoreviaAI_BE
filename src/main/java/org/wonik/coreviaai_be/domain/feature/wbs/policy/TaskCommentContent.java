package org.wonik.coreviaai_be.domain.feature.wbs.policy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 업무 코멘트 본문·멘션 목록의 경계 검증(FR-TSK-06). */
public final class TaskCommentContent {

	public static final int MAX_LENGTH = 4000;
	public static final int MAX_MENTIONS = 20;

	private TaskCommentContent() {
	}

	/** 앞뒤 공백을 제거하고, 비어 있거나 4,000자를 넘으면 거절한다. */
	public static String normalize(final String content) {
		if (content == null) {
			throw new CustomException(ErrorCode.INVALID_TASK_COMMENT);
		}
		final String normalized = content.strip();
		if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_TASK_COMMENT);
		}
		return normalized;
	}

	/** 중복을 첫 등장 순서로 없앤다. null은 빈 목록이다. 21명부터는 거절한다. */
	public static List<Long> mentionIds(final List<Long> mentionUserIds) {
		if (mentionUserIds == null || mentionUserIds.isEmpty()) {
			return List.of();
		}
		final LinkedHashSet<Long> unique = new LinkedHashSet<>();
		for (final Long userId : mentionUserIds) {
			if (userId == null || userId <= 0) {
				throw new CustomException(ErrorCode.INVALID_TASK_MENTION);
			}
			unique.add(userId);
		}
		if (unique.size() > MAX_MENTIONS) {
			throw new CustomException(ErrorCode.INVALID_TASK_MENTION);
		}
		return List.copyOf(new ArrayList<>(unique));
	}
}
