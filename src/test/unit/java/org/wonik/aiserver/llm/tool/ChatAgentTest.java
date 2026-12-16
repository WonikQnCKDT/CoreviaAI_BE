package org.wonik.aiserver.llm.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.LlmClient;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class ChatAgentTest {

	private final Clock clock = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);

	@Test
	@DisplayName("도구를 한 번 실행한 뒤 글자 답을 돌려주고, 같은 호출은 다시 실행하지 않는다")
	void runsToolOnceThenAnswers() {
		final List<String> executed = new ArrayList<>();
		final ScriptedClient client = new ScriptedClient(List.of(
			new LlmCompletion("", List.of(new LlmToolCall("call_1", "search_notes", "{\"query\":\"일정\"}")), "tool_calls"),
			new LlmCompletion("", List.of(new LlmToolCall("call_2", "search_notes", "{\"query\":\"일정\"}")), "tool_calls"),
			new LlmCompletion("소유한 노트에서 찾지 못했습니다.", List.of(), "stop")));
		final ChatAgent agent = new ChatAgent(client, new ToolResultLimiter(100), clock);

		final LlmCompletion result = agent.run(
			AiFeature.CHAT_ASSISTANT,
			List.of(LlmChatMessage.user("일정 찾아줘")),
			List.of(tool()),
			(name, arguments) -> {
				executed.add(name + ":" + arguments);
				return "{\"status\":\"OK\",\"items\":[]}";
			},
			clock.instant().plusSeconds(30),
			LlmDeltaListener.NONE,
			null);

		assertThat(result.content()).isEqualTo("소유한 노트에서 찾지 못했습니다.");
		assertThat(executed).containsExactly("search_notes:{\"query\":\"일정\"}");
		assertThat(client.seenToolResults()).contains("{\"error\":\"REPEATED_TOOL_CALL\"}");
	}

	@Test
	@DisplayName("도구 결과가 한도를 넘으면 잘라서 다음 호출에 넘긴다")
	void limitsToolResult() {
		final ScriptedClient client = new ScriptedClient(List.of(
			new LlmCompletion("", List.of(new LlmToolCall("call_1", "search_notes", "{\"query\":\"a\"}")), "tool_calls"),
			new LlmCompletion("요약", List.of(), "stop")));
		final ChatAgent agent = new ChatAgent(client, new ToolResultLimiter(20), clock);

		agent.run(AiFeature.CHAT_ASSISTANT, List.of(LlmChatMessage.user("q")), List.of(tool()),
			(name, arguments) -> "12345678901234567890EXTRA",
			null, LlmDeltaListener.NONE, null);

		assertThat(client.seenToolResults().get(0)).hasSize(20).endsWith("…[truncated]");
	}

	@Test
	@DisplayName("마감 시각이 지났으면 모델을 부르지 않는다")
	void deadlineStopsBeforeCall() {
		final ChatAgent agent = new ChatAgent(new ScriptedClient(List.of()), new ToolResultLimiter(100), clock);

		assertThatThrownBy(() -> agent.run(
			AiFeature.CHAT_ASSISTANT,
			List.of(LlmChatMessage.user("q")),
			List.of(),
			(name, arguments) -> "{}",
			clock.instant().minusSeconds(1),
			LlmDeltaListener.NONE,
			null))
			.isInstanceOf(CustomException.class)
			.extracting(ex -> ((CustomException) ex).getErrorCode())
			.isEqualTo(ErrorCode.AI_TIMEOUT);
	}

	private static LlmToolDefinition tool() {
		return new LlmToolDefinition("search_notes", "노트 검색", java.util.Map.of("type", "object"));
	}

	private static final class ScriptedClient implements LlmClient {
		private final List<LlmCompletion> completions;
		private final List<String> seenToolResults = new ArrayList<>();
		private int index;

		private ScriptedClient(final List<LlmCompletion> completions) {
			this.completions = completions;
		}

		@Override
		public String chat(final String systemPrompt, final String userPrompt) {
			throw new UnsupportedOperationException();
		}

		@Override
		public LlmCompletion complete(final LlmCompletionRequest request) {
			for (final LlmChatMessage message : request.messages()) {
				if ("tool".equals(message.role())) {
					seenToolResults.add(message.content());
				}
			}
			return completions.get(index++);
		}

		private List<String> seenToolResults() {
			return seenToolResults;
		}
	}
}
