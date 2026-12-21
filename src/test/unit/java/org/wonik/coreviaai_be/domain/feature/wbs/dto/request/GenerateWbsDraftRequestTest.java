package org.wonik.coreviaai_be.domain.feature.wbs.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.GenerateWbsDraftCommand;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.Validator;

class GenerateWbsDraftRequestTest {

	private static final String TOTAL_LIMIT_MESSAGE = "노트와 지식 허브·전사 공용 문서는 합쳐서 최대 5개까지 첨부할 수 있습니다";

	private static ValidatorFactory factory;
	private static Validator validator;

	@BeforeAll
	static void setUp() {
		factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@AfterAll
	static void tearDown() {
		factory.close();
	}

	@Test
	@DisplayName("노트와 지식 허브 문서를 합쳐 5개면 통과한다")
	void fiveAttachmentsPass() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(1L, 2L, 3L), List.of(10L, 11L)));
		assertThat(violations).isEmpty();
	}

	@Test
	@DisplayName("노트와 지식 허브 문서를 합쳐 6개면 막는다")
	void sixAttachmentsFail() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(1L, 2L, 3L), List.of(10L, 11L, 12L)));
		assertThat(violations).extracting(ConstraintViolation::getMessage)
			.contains(TOTAL_LIMIT_MESSAGE);
	}

	@Test
	@DisplayName("같은 번호를 중복으로 보내면 한 번으로 센다")
	void duplicatesCountOnce() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(1L, 1L, 2L), List.of(10L, 10L, 11L)));
		assertThat(violations).isEmpty();
	}

	@Test
	@DisplayName("지식 허브 문서만 5개 넘게 보내면 개별 상한에서 막는다")
	void knowledgeOnlyOverFiveFail() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(), List.of(1L, 2L, 3L, 4L, 5L, 6L)));
		assertThat(violations).extracting(ConstraintViolation::getMessage)
			.contains("지식 허브 문서는 최대 5개까지 첨부할 수 있습니다");
	}

	@Test
	@DisplayName("knowledgeIds를 보내지 않아도(null) 통과하고 빈 목록으로 바뀐다")
	void nullKnowledgeIdsAllowed() {
		final GenerateWbsDraftRequest request = request(List.of(1L), null);
		assertThat(validator.validate(request)).isEmpty();
		assertThat(request.toCommand().knowledgeIds()).isEmpty();
	}

	@Test
	@DisplayName("명령으로 바꿀 때 knowledgeIds는 중복 없이 순서를 지켜 넘긴다")
	void toCommandKeepsDistinctKnowledgeIds() {
		final GenerateWbsDraftCommand command = request(List.of(1L), List.of(10L, 11L, 10L)).toCommand();
		assertThat(command.noteIds()).containsExactly(1L);
		assertThat(command.knowledgeIds()).containsExactly(10L, 11L);
	}

	@Test
	@DisplayName("지식 허브 문서 번호가 0 이하이면 막는다")
	void nonPositiveKnowledgeIdFails() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(), List.of(0L)));
		assertThat(violations).extracting(ConstraintViolation::getMessage)
			.contains("지식 허브 문서 ID가 올바르지 않습니다");
	}

	@Test
	@DisplayName("노트, 지식 허브, 전사 공용 문서를 합쳐 5개면 통과한다")
	void fiveAttachmentsAcrossThreeKindsPass() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(1L, 2L), List.of(10L, 11L), List.of(20L)));
		assertThat(violations).isEmpty();
	}

	@Test
	@DisplayName("노트, 지식 허브, 전사 공용 문서를 합쳐 6개면 막는다")
	void sixAttachmentsAcrossThreeKindsFail() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(1L, 2L), List.of(10L, 11L), List.of(20L, 21L)));
		assertThat(violations).extracting(ConstraintViolation::getMessage)
			.contains(TOTAL_LIMIT_MESSAGE);
	}

	@Test
	@DisplayName("전사 공용 문서만 5개 넘게 보내면 개별 상한에서 막는다")
	void companyOnlyOverFiveFail() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(), List.of(), List.of(1L, 2L, 3L, 4L, 5L, 6L)));
		assertThat(violations).extracting(ConstraintViolation::getMessage)
			.contains("전사 공용 문서는 최대 5개까지 첨부할 수 있습니다");
	}

	@Test
	@DisplayName("companyNoteIds를 보내지 않아도(null) 통과하고 빈 목록으로 바뀐다")
	void nullCompanyNoteIdsAllowed() {
		final GenerateWbsDraftRequest request = request(List.of(1L), List.of(), null);
		assertThat(validator.validate(request)).isEmpty();
		assertThat(request.toCommand().companyNoteIds()).isEmpty();
	}

	@Test
	@DisplayName("전사 공용 문서 번호가 0 이하이면 막는다")
	void nonPositiveCompanyNoteIdFails() {
		final Set<ConstraintViolation<GenerateWbsDraftRequest>> violations =
			validator.validate(request(List.of(), List.of(), List.of(0L)));
		assertThat(violations).extracting(ConstraintViolation::getMessage)
			.contains("전사 공용 문서 ID가 올바르지 않습니다");
	}

	private static GenerateWbsDraftRequest request(final List<Long> noteIds, final List<Long> knowledgeIds) {
		return request(noteIds, knowledgeIds, List.of());
	}

	private static GenerateWbsDraftRequest request(final List<Long> noteIds, final List<Long> knowledgeIds,
		final List<Long> companyNoteIds) {
		return new GenerateWbsDraftRequest("발주 시스템 구축", null, List.of(), null, noteIds, knowledgeIds,
			companyNoteIds);
	}
}
