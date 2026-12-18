package org.wonik.coreviaai_be.domain.feature.board.pagination;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 고정 여부와 id를 묶은 목록 커서. 고정 글이 먼저이고, 같은 그룹에서는 id 내림차순이다. */
public record BoardPostCursor(boolean pinned, long id) {

	private static final String PREFIX = "board1";
	private static final int MAX_LENGTH = 256;

	public static String encode(final boolean pinned, final long id) {
		final String payload = PREFIX + "|" + (pinned ? "1" : "0") + "|" + id;
		return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
	}

	/** @return 커서가 없으면 null(첫 페이지). 형식이 맞지 않으면 INVALID_CURSOR. */
	public static BoardPostCursor decode(final String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			if (value.length() > MAX_LENGTH) {
				throw new IllegalArgumentException();
			}
			final String[] fields = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)
				.split("\\|", -1);
			if (fields.length != 3 || !PREFIX.equals(fields[0])) {
				throw new IllegalArgumentException();
			}
			final boolean pinned = switch (fields[1]) {
				case "1" -> true;
				case "0" -> false;
				default -> throw new IllegalArgumentException();
			};
			final long id = Long.parseLong(fields[2]);
			if (id <= 0) {
				throw new IllegalArgumentException();
			}
			return new BoardPostCursor(pinned, id);
		} catch (final RuntimeException invalid) {
			throw new CustomException(ErrorCode.INVALID_CURSOR);
		}
	}
}
