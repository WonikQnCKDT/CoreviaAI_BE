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

	@Test
	void acceptsRequestWithoutKey() {
		assertThat(nameViolations("테스트 템플릿")).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   "})
	void rejectsBlankName(final String name) {
		assertThat(nameViolations(name)).isNotEmpty();
	}

	@Test
	void rejectsNameLongerThanLimit() {
		assertThat(nameViolations("가".repeat(101))).isNotEmpty();
	}

	private static List<String> nameViolations(final String name) {
		return VALIDATOR.validate(request(name)).stream()
			.filter(violation -> "name".equals(violation.getPropertyPath().toString()))
			.map(violation -> violation.getMessage())
			.toList();
	}

	private static CreateProjectTemplateRequest request(final String name) {
		return new CreateProjectTemplateRequest(
			name,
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
