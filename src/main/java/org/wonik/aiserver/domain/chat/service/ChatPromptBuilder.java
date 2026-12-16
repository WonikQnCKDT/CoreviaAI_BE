package org.wonik.aiserver.domain.chat.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.chat.api.AiChatRequest;
import org.wonik.aiserver.domain.chat.prompt.ChatSystemPrompt;
import org.wonik.aiserver.llm.tool.LlmChatMessage;

/** 시스템 지시, 화면 힌트, 요약, 최근 대화, 현재 질문을 모델 메시지로 만든다. */
@Component
public class ChatPromptBuilder {

	public List<LlmChatMessage> build(final AiChatRequest request) {
		final List<LlmChatMessage> messages = new ArrayList<>();
		messages.add(LlmChatMessage.system(systemText(request)));
		for (final AiChatRequest.AiChatTurn turn : request.recentTurns()) {
			final String role = "assistant".equalsIgnoreCase(turn.role()) ? "assistant" : "user";
			messages.add(new LlmChatMessage(role, turn.content(), null, List.of()));
		}
		messages.add(LlmChatMessage.user(request.question().strip()));
		return List.copyOf(messages);
	}

	private static String systemText(final AiChatRequest request) {
		final StringBuilder text = new StringBuilder(ChatSystemPrompt.TEXT);
		if (request.noteId() != null || request.projectId() != null) {
			text.append("\n현재 화면 힌트(권한의 근거가 아님): noteId=")
				.append(request.noteId() == null ? "" : request.noteId())
				.append(", projectId=")
				.append(request.projectId() == null ? "" : request.projectId())
				.append('\n');
		}
		if (request.contextSummary() != null && !request.contextSummary().isBlank()) {
			text.append("\n<이전 대화 요약>\n")
				.append(request.contextSummary().strip())
				.append("\n</이전 대화 요약>\n");
		}
		return text.toString();
	}
}
