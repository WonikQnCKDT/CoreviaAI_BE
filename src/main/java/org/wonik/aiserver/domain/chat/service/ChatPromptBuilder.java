package org.wonik.aiserver.domain.chat.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.chat.api.AiChatRequest;
import org.wonik.aiserver.domain.chat.prompt.ChatSystemPrompt;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 시스템 지시, 오늘 날짜, 화면 힌트, 요약, 최근 대화를 모델 메시지로 만든다. 현재 질문은 호출부가 따로 붙인다.
 * <p>
 * 모델은 오늘 날짜를 모르므로 "다음 주 수요일", "12월 24일" 같은 표현을 풀 수 있게 한국 날짜와 요일을 넣는다.
 * 서버 Clock은 UTC이므로 날짜는 {@link BusinessCalendar#today(Clock)}로 구한다.
 */
@Component
public class ChatPromptBuilder {

	private final Clock clock;

	public ChatPromptBuilder(final Clock clock) {
		this.clock = clock;
	}

	public String systemText(final AiChatRequest request) {
		final StringBuilder text = new StringBuilder(ChatSystemPrompt.TEXT);
		final LocalDate today = BusinessCalendar.today(clock);
		text.append("\n오늘(한국 시간): ")
			.append(today)
			.append(' ')
			.append(today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.KOREAN))
			.append(". 날짜와 요일 표현은 이 날을 기준으로 계산하라.\n");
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
