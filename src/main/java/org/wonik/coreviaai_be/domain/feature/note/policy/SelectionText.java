package org.wonik.coreviaai_be.domain.feature.note.policy;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 화면에서 선택한 텍스트(FR-PSN-07). 원문 그대로 저장하고 비어 있거나 너무 길면 거절한다. */
public final class SelectionText {

	public static final int MAX_LENGTH = 4000;
	public static final int DOCUMENT_MAX_LENGTH = 50_000;

	private SelectionText() {
	}

	public static String normalize(final String raw) {
		final String text = raw == null ? "" : raw.strip();
		if (text.isEmpty() || text.length() > MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_SELECTION);
		}
		return text;
	}

	public static String titleOf(final String text) {
		final String line = text.lines().findFirst().orElse("선택 내용").strip();
		final String title = line.isEmpty() ? "선택 내용" : line;
		return title.length() > 200 ? title.substring(0, 200) : title;
	}

	public static String document(final String raw) {
		if (raw == null || raw.isBlank() || raw.length() > DOCUMENT_MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_SELECTION);
		}
		return raw;
	}
}
