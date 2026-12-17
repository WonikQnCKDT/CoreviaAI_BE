package org.wonik.coreviaai_be.domain.feature.note.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class SelectionTextTest {

	@Test
	void keepsTextInsideTheLimitAndBuildsAShortTitle() {
		final String text = "가".repeat(SelectionText.MAX_LENGTH);
		assertThat(SelectionText.normalize("  " + text + "  ")).isEqualTo(text);
		assertThat(SelectionText.titleOf("첫 줄\n둘째")).isEqualTo("첫 줄");
	}

	@Test
	void rejectsEmptyAndTooLongText() {
		assertThatThrownBy(() -> SelectionText.normalize("  "))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_SELECTION));
		assertThatThrownBy(() -> SelectionText.normalize("가".repeat(SelectionText.MAX_LENGTH + 1)))
			.isInstanceOf(CustomException.class);
	}

	@Test
	void acceptsDocumentContentUpToTheNoteLimitAndRejectsInvalidContent() {
		final String document = "문서".repeat(SelectionText.DOCUMENT_MAX_LENGTH / 2);
		assertThat(SelectionText.document(document)).isEqualTo(document);
		assertThatThrownBy(() -> SelectionText.document(" "))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_SELECTION));
		assertThatThrownBy(() -> SelectionText.document(document + "초과"))
			.isInstanceOf(CustomException.class);
	}
}
