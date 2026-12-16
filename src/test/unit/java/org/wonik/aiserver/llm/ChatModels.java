package org.wonik.aiserver.llm;

import java.util.List;
import java.util.function.BiFunction;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import reactor.core.publisher.Flux;

/** 단위 테스트에서 동기 모델 호출의 답만 바꿔 끼운다. */
public final class ChatModels {

	private ChatModels() {
	}

	public static ChatResponse reply(final String text) {
		return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
	}

	public static ChatModel answering(final BiFunction<String, String, String> answer) {
		return answering((feature, system, user) -> answer.apply(system, user));
	}

	public static ChatModel answering(final PromptAnswer answer) {
		return new ChatModel() {
			@Override
			public ChatResponse call(final Prompt prompt) {
				return reply(answer.answer(AiPrompt.feature(prompt), AiPrompt.system(prompt), AiPrompt.user(prompt).getText()));
			}

			@Override
			public Flux<ChatResponse> stream(final Prompt prompt) {
				return Flux.just(call(prompt));
			}
		};
	}

	@FunctionalInterface
	public interface PromptAnswer {
		String answer(AiFeature feature, String system, String user);
	}
}
