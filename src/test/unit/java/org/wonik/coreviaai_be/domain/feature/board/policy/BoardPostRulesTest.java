package org.wonik.coreviaai_be.domain.feature.board.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class BoardPostRulesTest {

	@Test
	@DisplayName("제목은 공백을 빼고 1자 이상 200자까지다")
	void titleBlankAndLengthBoundary() {
		assertThat(BoardPostRules.title("a".repeat(200))).hasSize(200);
		assertThat(BoardPostRules.title("  공지  ")).isEqualTo("공지");

		assertInvalid(() -> BoardPostRules.title(null));
		assertInvalid(() -> BoardPostRules.title(""));
		assertInvalid(() -> BoardPostRules.title("   "));
		assertInvalid(() -> BoardPostRules.title("a".repeat(201)));
	}

	@Test
	@DisplayName("본문은 비울 수 있고 4000자 경계를 넘으면 거절한다")
	void bodyLengthBoundary() {
		assertThat(BoardPostRules.body(null)).isNull();
		assertThat(BoardPostRules.body("b".repeat(4_000))).hasSize(4_000);
		assertInvalid(() -> BoardPostRules.body("b".repeat(4_001)));
	}

	@Test
	@DisplayName("첨부는 최대 10개이고 중복·빈 값은 거절한다")
	void attachmentBoundary() {
		assertThat(BoardPostRules.fileIds(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L))).hasSize(10);
		assertInvalid(() -> BoardPostRules.fileIds(null));
		assertInvalid(() -> BoardPostRules.fileIds(List.of(1L, 1L)));
		assertInvalid(() -> BoardPostRules.fileIds(java.util.Arrays.asList(1L, null)));
		assertInvalid(() -> BoardPostRules.fileIds(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L)));
		assertInvalid(() -> BoardPostRules.pinned(null));
	}

	private static void assertInvalid(final Runnable call) {
		assertThatThrownBy(call::run)
			.isInstanceOf(CustomException.class)
			.extracting(ex -> ((CustomException) ex).getErrorCode())
			.isEqualTo(ErrorCode.INVALID_BOARD_POST);
	}
}
