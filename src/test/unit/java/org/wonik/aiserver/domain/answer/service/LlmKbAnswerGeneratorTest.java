package org.wonik.aiserver.domain.answer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerResult;
import org.wonik.aiserver.domain.answer.api.AiKbDocument;
import org.wonik.aiserver.domain.answer.policy.KbAnswerResponseParser;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.aiserver.llm.ChatModels;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

class LlmKbAnswerGeneratorTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final ChatModel client = mock(ChatModel.class);
	private final LlmKbAnswerGenerator generator = new LlmKbAnswerGenerator(
		new KbPromptBuilder(jsonMapper), client, new KbAnswerResponseParser(jsonMapper));
	private final AiKbAnswerRequest request = new AiKbAnswerRequest("배포 일정은 언제야?",
		List.of(new AiKbDocument(12L, "릴리스 규칙", "정기 배포는 매주 목요일이다.")));

	@Test
	void sendsQuestionAndDocumentsWithKbAnswerFeatureAndReturnsAnswer() {
		when(client.call(any(Prompt.class))).thenAnswer(call -> {
			final Prompt prompt = call.getArgument(0);
			assertThat(AiPrompt.feature(prompt)).isEqualTo(AiFeature.KB_ANSWER);
			assertThat(AiPrompt.user(prompt).getText()).contains("배포 일정은 언제야?", "정기 배포는 매주 목요일이다.");
			return ChatModels.reply("{\"found\":true,\"answer\":\"정기 배포는 매주 목요일입니다.\",\"usedDocumentIds\":[12]}");
		});

		final AiKbAnswerResult result = generator.answer(request);

		assertThat(result.found()).isTrue();
		assertThat(result.answer()).isEqualTo("정기 배포는 매주 목요일입니다.");
		assertThat(result.usedDocumentIds()).containsExactly(12L);
	}

	@Test
	void returnsNotFoundWhenModelSaysNoEvidence() {
		when(client.call(any(Prompt.class)))
			.thenReturn(ChatModels.reply("{\"found\":false,\"answer\":null,\"usedDocumentIds\":[]}"));

		final AiKbAnswerResult result = generator.answer(request);

		assertThat(result.found()).isFalse();
		assertThat(result.answer()).isNull();
		assertThat(result.usedDocumentIds()).isEmpty();
	}

	@Test
	void rejectsAnswerThatPointsToDocumentNotInRequest() {
		when(client.call(any(Prompt.class)))
			.thenReturn(ChatModels.reply("{\"found\":true,\"answer\":\"답\",\"usedDocumentIds\":[99]}"));

		assertThatThrownBy(() -> generator.answer(request))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
	}

	@Test
	void passesLlmErrorsThrough() {
		when(client.call(any(Prompt.class)))
			.thenThrow(new CustomException(ErrorCode.AI_TIMEOUT));

		assertThatThrownBy(() -> generator.answer(request))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
	}

	@Test
	void doesNotCallLlmWhenThereAreNoDocuments() {
		final AiKbAnswerRequest empty = new AiKbAnswerRequest("질문", List.of());

		assertThatThrownBy(() -> generator.answer(empty)).isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(client);
	}

	@Test
	void failsWithTimeoutAndStopsWaitingWhenLlmIsTooSlow() {
		final LlmKbAnswerGenerator shortLimit = new LlmKbAnswerGenerator(
			new KbPromptBuilder(jsonMapper), client, new KbAnswerResponseParser(jsonMapper), Duration.ofMillis(100));
		when(client.call(any(Prompt.class))).thenAnswer(call -> {
			Thread.sleep(5_000);
			return ChatModels.reply("{\"found\":false,\"answer\":null,\"usedDocumentIds\":[]}");
		});

		final long startedAt = System.nanoTime();
		assertThatThrownBy(() -> shortLimit.answer(request))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
		final Duration waited = Duration.ofNanos(System.nanoTime() - startedAt);

		assertThat(waited).isLessThan(Duration.ofSeconds(3));
	}

	@Test
	void rejectsNonPositiveTimeLimit() {
		assertThatThrownBy(() -> new LlmKbAnswerGenerator(
			new KbPromptBuilder(jsonMapper), client, new KbAnswerResponseParser(jsonMapper), Duration.ZERO))
			.isInstanceOf(IllegalArgumentException.class);
	}
}