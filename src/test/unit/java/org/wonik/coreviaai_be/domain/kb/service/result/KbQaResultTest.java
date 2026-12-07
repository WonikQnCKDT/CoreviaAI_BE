package org.wonik.coreviaai_be.domain.kb.service.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class KbQaResultTest {

	private static final KbEvidence EVIDENCE = new KbEvidence(12L, 3, "릴리스 규칙", "정기 배포는 목요일이다.", 2);

	@Test
	void answeredKeepsAnswerAndSourcesAndIsAiDraft() {
		final KbQaResult result = KbQaResult.answered("정기 배포는 목요일입니다.", List.of(EVIDENCE));

		assertThat(result.found()).isTrue();
		assertThat(result.answer()).isEqualTo("정기 배포는 목요일입니다.");
		assertThat(result.aiGenerated()).isTrue();
		assertThat(result.sources()).containsExactly(EVIDENCE);
	}

	@Test
	void noEvidenceHasFixedMessageAndIsNotAiDraft() {
		final KbQaResult result = KbQaResult.noEvidence();

		assertThat(result.found()).isFalse();
		assertThat(result.answer()).isEqualTo("관련 문서 없음");
		assertThat(result.aiGenerated()).isFalse();
		assertThat(result.sources()).isEmpty();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"  "})
	void rejectsAnswerThatIsBlank(final String answer) {
		assertThatThrownBy(() -> KbQaResult.answered(answer, List.of(EVIDENCE)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsAnswerWithoutSources() {
		assertThatThrownBy(() -> KbQaResult.answered("답", List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> KbQaResult.answered("답", null))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
