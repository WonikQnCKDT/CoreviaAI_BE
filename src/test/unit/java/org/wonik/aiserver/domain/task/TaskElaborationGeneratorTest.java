package org.wonik.aiserver.domain.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayDeque;
import java.util.Queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.wonik.aiserver.llm.ChatModels;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

class TaskElaborationGeneratorTest {

	private static final String VALID = """
		{"goal":"목표","deliverable":"결과","completionConditions":"조건","questions":["근거는?"]}
		""";

	private final TaskElaborationParser parser = new TaskElaborationParser(JsonMapper.builder().build());

	@Test
	@DisplayName("JSON이 아니면 거절하고, 한 번 다시 호출한 뒤 그 답을 그대로 둔다")
	void rejectsNonJsonThenRetriesOnce() {
		final ScriptedClient client = new ScriptedClient("not-json", VALID);
		final TaskElaborationGenerator generator = new TaskElaborationGenerator(parser, client);

		final TaskElaborationContent content = generator.generate(sample());

		assertThat(client.calls).isEqualTo(2);
		assertThat(content.goal()).isEqualTo("목표");
		assertThat(content.questions()).containsExactly("근거는?");
	}

	@Test
	@DisplayName("다시 받은 답도 JSON이 아니면 AI_GENERATION_FAILED이고 호출은 두 번이다")
	void secondFailureStops() {
		final ScriptedClient client = new ScriptedClient("not-json", "still no");
		final TaskElaborationGenerator generator = new TaskElaborationGenerator(parser, client);

		assertThatThrownBy(() -> generator.generate(sample()))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.AI_GENERATION_FAILED);
		assertThat(client.calls).isEqualTo(2);
	}

	private static TaskElaborationSource sample() {
		return new TaskElaborationSource("제목", "설명", null, java.util.List.of());
	}

	private static final class ScriptedClient implements org.springframework.ai.chat.model.ChatModel {
		private final Queue<String> answers = new ArrayDeque<>();
		private int calls;

		private ScriptedClient(final String first, final String second) {
			answers.add(first);
			answers.add(second);
		}

		@Override
		public ChatResponse call(final Prompt prompt) {
			calls++;
			return ChatModels.reply(answers.remove());
		}
	}
}
