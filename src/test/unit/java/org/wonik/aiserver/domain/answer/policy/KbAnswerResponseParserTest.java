package org.wonik.aiserver.domain.answer.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerResult;
import org.wonik.aiserver.domain.answer.api.AiKbDocument;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

class KbAnswerResponseParserTest {

	private final KbAnswerResponseParser parser = new KbAnswerResponseParser(JsonMapper.builder().build());
	private final AiKbAnswerRequest request = new AiKbAnswerRequest("질문",
		List.of(new AiKbDocument(12L, "문서 A", "본문 A"), new AiKbDocument(15L, "문서 B", "본문 B")));

	@Test
	void readsAnswerWithUsedDocuments() {
		final AiKbAnswerResult result = parser.parse(request,
			"{\"found\":true,\"answer\":\"정기 배포는 목요일입니다.\",\"usedDocumentIds\":[12]}");

		assertThat(result.found()).isTrue();
		assertThat(result.answer()).isEqualTo("정기 배포는 목요일입니다.");
		assertThat(result.usedDocumentIds()).containsExactly(12L);
	}

	@Test
	void ignoresTextAndCodeBlockAroundJson() {
		final AiKbAnswerResult result = parser.parse(request,
			"설명입니다\n```json\n{\"found\":true,\"answer\":\"답\",\"usedDocumentIds\":[12]}\n```");

		assertThat(result.found()).isTrue();
		assertThat(result.usedDocumentIds()).containsExactly(12L);
	}

	@Test
	void acceptsIdsAsStringsOrDecimalsAndRemovesDuplicates() {
		final AiKbAnswerResult result = parser.parse(request,
			"{\"found\":true,\"answer\":\"답\",\"usedDocumentIds\":[\"15\",12.0,15]}");

		assertThat(result.usedDocumentIds()).containsExactly(15L, 12L);
	}

	@Test
	void returnsNotFoundWithoutAnswerEvenIfModelWroteOne() {
		final AiKbAnswerResult result = parser.parse(request,
			"{\"found\":false,\"answer\":\"몰라요\",\"usedDocumentIds\":[12]}");

		assertThat(result.found()).isFalse();
		assertThat(result.answer()).isNull();
		assertThat(result.usedDocumentIds()).isEmpty();
	}

	@Test
	void rejectsAnswersThatBreakTheRules() {
		final List<String> badAnswers = List.of(
			"",
			"JSON 없이 설명만 있는 답",
			"{\"answer\":\"답\",\"usedDocumentIds\":[12]}",
			"{\"found\":\"maybe\",\"answer\":\"답\",\"usedDocumentIds\":[12]}",
			"{\"found\":true,\"usedDocumentIds\":[12]}",
			"{\"found\":true,\"answer\":\"  \",\"usedDocumentIds\":[12]}",
			"{\"found\":true,\"answer\":\"답\"}",
			"{\"found\":true,\"answer\":\"답\",\"usedDocumentIds\":[]}",
			"{\"found\":true,\"answer\":\"답\",\"usedDocumentIds\":[\"abc\"]}",
			"{\"found\":true,\"answer\":\"답\",\"usedDocumentIds\":[99]}",
			"{\"found\":true,\"answer\":\"" + "가".repeat(3001) + "\",\"usedDocumentIds\":[12]}");

		for (final String text : badAnswers) {
			assertThatThrownBy(() -> parser.parse(request, text))
				.isInstanceOfSatisfying(CustomException.class,
					e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
		}
		assertThatThrownBy(() -> parser.parse(request, null)).isInstanceOf(CustomException.class);
	}
}
