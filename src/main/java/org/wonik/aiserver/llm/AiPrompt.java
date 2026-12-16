package org.wonik.aiserver.llm;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 동기 LLM 호출이 {@code OpenAiChatModel}에 넘기는 프롬프트.
 * 기능과 JSON 스키마는 사용자 메시지 메타데이터에만 두고, 서버로 보내는 본문에는 넣지 않는다.
 */
public final class AiPrompt {

	static final String FEATURE = "aiFeature";
	static final String SCHEMA = "aiJsonSchema";

	private AiPrompt() {
	}

	public static Prompt of(final AiFeature feature, final String systemPrompt, final String userPrompt) {
		return of(feature, systemPrompt, userPrompt, null);
	}

	public static Prompt of(
		final AiFeature feature,
		final String systemPrompt,
		final String userPrompt,
		final Map<String, Object> jsonSchema
	) {
		final Map<String, Object> metadata = new LinkedHashMap<>();
		if (feature != null) {
			metadata.put(FEATURE, feature);
		}
		if (jsonSchema != null) {
			metadata.put(SCHEMA, jsonSchema);
		}
		return new Prompt(java.util.List.of(
			new SystemMessage(systemPrompt == null ? "" : systemPrompt),
			UserMessage.builder().text(userPrompt == null ? "" : userPrompt).metadata(metadata).build()));
	}

	public static String text(final ChatResponse response) {
		if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		final String text = response.getResult().getOutput().getText();
		if (text == null) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		return text;
	}

	public static AiFeature feature(final Prompt prompt) {
		final Object value = user(prompt).getMetadata().get(FEATURE);
		if (value instanceof AiFeature feature) {
			return feature;
		}
		return AiFeature.WBS_DRAFT;
	}

	public static String system(final Prompt prompt) {
		for (final Message message : prompt.getInstructions()) {
			if (message instanceof SystemMessage) {
				return message.getText();
			}
		}
		return "";
	}

	public static UserMessage user(final Prompt prompt) {
		UserMessage found = null;
		for (final Message message : prompt.getInstructions()) {
			if (message instanceof UserMessage userMessage) {
				found = userMessage;
			}
		}
		if (found == null) {
			throw new IllegalArgumentException("지시문과 처리할 내용은 비어 있을 수 없다");
		}
		return found;
	}

	@SuppressWarnings("unchecked")
	static Map<String, Object> schema(final Prompt prompt) {
		final Object value = user(prompt).getMetadata().get(SCHEMA);
		if (value instanceof Map<?, ?> raw) {
			return (Map<String, Object>) raw;
		}
		return null;
	}
}
