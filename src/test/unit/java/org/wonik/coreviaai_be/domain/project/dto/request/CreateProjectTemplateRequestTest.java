package org.wonik.coreviaai_be.domain.project.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;

class CreateProjectTemplateRequestTest {

	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	@ParameterizedTest
	@ValueSource(strings = {"AB", "IT_PROJECT", "A2345678901234567890"})
	void acceptsKeysAtAndInsideBoundaries(final String key) {
		assertThat(keyViolations(key)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {"A", "A23456789012345678901", "ab", "1ABC", "AB-C", "AB C"})
	void rejectsKeysOutsideRules(final String key) {
		assertThat(keyViolations(key)).isNotEmpty();
	}

	@Test
	void rejectsBlankKey() {
		assertThat(keyViolations("")).isNotEmpty();
	}

	private static List<String> keyViolations(final String key) {
		return VALIDATOR.validate(request(key)).stream()
			.filter(violation -> "templateKey".equals(violation.getPropertyPath().toString()))
			.map(violation -> violation.getMessage())
			.toList();
	}

	private static CreateProjectTemplateRequest request(final String key) {
		return new CreateProjectTemplateRequest(
			key,
			"테스트 템플릿",
			Methodology.NONE,
			null,
			List.of(),
			Set.of(ProjectActor.PM),
			Set.of(ProjectFeature.FILE),
			List.of(),
			null
		);
	}
}
