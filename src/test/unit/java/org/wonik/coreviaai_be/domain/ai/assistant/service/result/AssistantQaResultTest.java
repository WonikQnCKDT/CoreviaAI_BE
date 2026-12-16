package org.wonik.coreviaai_be.domain.ai.assistant.service.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AssistantQaResultTest {

	private static final KnowledgeEvidence EVIDENCE = new KnowledgeEvidence(12L, 3, "릴리스 규칙", "정기 배포는 목요일이다.", 2);

	@Test
	void answeredKeepsAnswerAndSourcesAndIsAiDraft() {
		final AssistantQaResult result = AssistantQaResult.answered("정기 배포는 목요일입니다.", List.of(EVIDENCE));

		assertThat(result.found()).isTrue();
		assertThat(result.answer()).isEqualTo("정기 배포는 목요일입니다.");
		assertThat(result.aiGenerated()).isTrue();
		assertThat(result.sources()).containsExactly(EVIDENCE);
	}

	@Test
	void noEvidenceHasFixedMessageAndIsNotAiDraft() {
		final AssistantQaResult result = AssistantQaResult.noEvidence();

		assertThat(result.found()).isFalse();
		assertThat(result.answer()).isEqualTo("관련 문서 없음");
		assertThat(result.aiGenerated()).isFalse();
		assertThat(result.sources()).isEmpty();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"  "})
	void rejectsAnswerThatIsBlank(final String answer) {
		assertThatThrownBy(() -> AssistantQaResult.answered(answer, List.of(EVIDENCE)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsAnswerWithoutSources() {
		assertThatThrownBy(() -> AssistantQaResult.answered("답", List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AssistantQaResult.answered("답", null))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
