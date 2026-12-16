package org.wonik.coreviaai_be.domain.feature.wbs.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class TaskCommentContentTest {

	@Test
	void stripsContentAndKeepsTheLengthBoundary() {
		assertThat(TaskCommentContent.normalize("  확인  ")).isEqualTo("확인");
		assertThat(TaskCommentContent.normalize("가".repeat(TaskCommentContent.MAX_LENGTH)))
			.hasSize(TaskCommentContent.MAX_LENGTH);
	}

	@Test
	void rejectsEmptyOversizedAndMissingContent() {
		assertThatThrownBy(() -> TaskCommentContent.normalize(null))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.INVALID_TASK_COMMENT);
		assertThatThrownBy(() -> TaskCommentContent.normalize("   "))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.INVALID_TASK_COMMENT);
		assertThatThrownBy(() -> TaskCommentContent.normalize("가".repeat(TaskCommentContent.MAX_LENGTH + 1)))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.INVALID_TASK_COMMENT);
	}

	@Test
	void collapsesDuplicateMentionsAndRejectsTheBoundaryPastTwenty() {
		assertThat(TaskCommentContent.mentionIds(null)).isEmpty();
		assertThat(TaskCommentContent.mentionIds(List.of(3L, 3L, 1L))).containsExactly(3L, 1L);

		assertThatThrownBy(() -> TaskCommentContent.mentionIds(List.of(0L)))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.INVALID_TASK_MENTION);
		final List<Long> tooMany = java.util.stream.LongStream.rangeClosed(1, 21).boxed().toList();
		assertThatThrownBy(() -> TaskCommentContent.mentionIds(tooMany))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.INVALID_TASK_MENTION);
	}
}
