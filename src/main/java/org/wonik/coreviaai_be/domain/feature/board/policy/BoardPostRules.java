package org.wonik.coreviaai_be.domain.feature.board.policy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.board.entity.BoardPost;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 게시글 제목·본문·고정·첨부 개수 규칙(FR-DOC-04). 화면 문구가 아니라 저장 계약이다. */
public final class BoardPostRules {

	public static final int MAX_ATTACHMENTS = 10;

	private BoardPostRules() {
	}

	/** 앞뒤 공백을 뺀 제목. 비어 있거나 200자를 넘으면 INVALID_BOARD_POST. */
	public static String title(final String raw) {
		if (raw == null) {
			throw new CustomException(ErrorCode.INVALID_BOARD_POST);
		}
		final String title = raw.strip();
		if (title.isEmpty() || title.length() > BoardPost.TITLE_MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_BOARD_POST);
		}
		return title;
	}

	/** 본문은 비울 수 있다. 4,000자를 넘으면 INVALID_BOARD_POST. */
	public static String body(final String raw) {
		if (raw != null && raw.length() > BoardPost.BODY_MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_BOARD_POST);
		}
		return raw;
	}

	public static boolean pinned(final Boolean pinned) {
		if (pinned == null) {
			throw new CustomException(ErrorCode.INVALID_BOARD_POST);
		}
		return pinned;
	}

	/** 첨부 파일 id 목록. 최대 10개이며 null·0 이하·중복은 INVALID_BOARD_POST. */
	public static List<Long> fileIds(final List<Long> raw) {
		if (raw == null || raw.size() > MAX_ATTACHMENTS) {
			throw new CustomException(ErrorCode.INVALID_BOARD_POST);
		}
		final Set<Long> seen = new HashSet<>();
		for (final Long fileId : raw) {
			if (fileId == null || fileId <= 0 || !seen.add(fileId)) {
				throw new CustomException(ErrorCode.INVALID_BOARD_POST);
			}
		}
		return List.copyOf(raw);
	}
}
