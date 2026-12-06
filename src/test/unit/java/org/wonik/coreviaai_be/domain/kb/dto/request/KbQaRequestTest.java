package org.wonik.coreviaai_be.domain.kb.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

class KbQaRequestTest {

	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	@ParameterizedTest
	@ValueSource(strings = {"가", "배포 일정은 언제야?"})
	void acceptsShortQuestions(final String question) {
		assertThat(VALIDATOR.validate(new KbQaRequest(question))).isEmpty();
	}

	@Test
	void acceptsQuestionAtMaxLength() {
		assertThat(VALIDATOR.validate(new KbQaRequest("가".repeat(500)))).isEmpty();
	}

	@Test
	void rejectsQuestionOverMaxLength() {
		assertThat(VALIDATOR.validate(new KbQaRequest("가".repeat(501)))).isNotEmpty();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "\n\t"})
	void rejectsNullOrBlankQuestion(final String question) {
		assertThat(VALIDATOR.validate(new KbQaRequest(question))).isNotEmpty();
	}

	@Test
	void toStringDoesNotShowQuestion() {
		assertThat(new KbQaRequest("비밀 질문").toString()).doesNotContain("비밀 질문");
	}
}
