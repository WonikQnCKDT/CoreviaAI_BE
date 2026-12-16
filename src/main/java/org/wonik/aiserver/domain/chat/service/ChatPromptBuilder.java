package org.wonik.aiserver.domain.chat.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.chat.api.AiChatRequest;
import org.wonik.aiserver.domain.chat.prompt.ChatSystemPrompt;

/** 시스템 지시, 화면 힌트, 요약, 최근 대화를 모델 메시지로 만든다. 현재 질문은 호출부가 따로 붙인다. */
@Component
public class ChatPromptBuilder {

	public String systemText(final AiChatRequest request) {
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

	public List<Message> history(final AiChatRequest request) {
		final List<Message> messages = new ArrayList<>();
		for (final AiChatRequest.AiChatTurn turn : request.recentTurns()) {
			if ("assistant".equalsIgnoreCase(turn.role())) {
				messages.add(new AssistantMessage(turn.content()));
			} else {
				messages.add(new UserMessage(turn.content()));
			}
		}
		return List.copyOf(messages);
	}
}
