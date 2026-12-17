package org.wonik.aiserver.domain.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.chat.api.AiChatRequest;
import org.wonik.aiserver.domain.chat.prompt.ChatSystemPrompt;

class ChatPromptBuilderTest {

	@Test
	@DisplayName("시스템 지시에 한국 날짜와 요일을 넣는다")
	void addsKoreanTodayAndWeekday() {
		final String text = builder("2026-12-17T03:00:00Z").systemText(request(null));

		assertThat(text)
			.startsWith(ChatSystemPrompt.TEXT)
			.contains("오늘(한국 시간): 2026-12-17 목요일.");
	}

	@Test
	@DisplayName("UTC로는 전날이어도 한국 자정이 지나면 한국 날짜를 쓴다(자정 직전·직후)")
	void followsKoreanMidnight() {
		assertThat(builder("2026-12-16T15:00:00Z").systemText(request(null)))
			.contains("오늘(한국 시간): 2026-12-17 목요일.");
		assertThat(builder("2026-12-16T14:59:59Z").systemText(request(null)))
			.contains("오늘(한국 시간): 2026-12-16 수요일.");
	}

	@Test
	@DisplayName("화면 힌트와 대화 요약은 기존처럼 나오고, 오늘 날짜 줄이 그 앞에 온다")
	void keepsScreenHintAndSummary() {
		final String text = builder("2026-12-17T03:00:00Z").systemText(request(7L));

		assertThat(text).contains(
			"현재 화면 힌트(권한의 근거가 아님): noteId=, projectId=7",
			"<이전 대화 요약>\n지난 대화\n</이전 대화 요약>");
		assertThat(text.indexOf("오늘(한국 시간)")).isLessThan(text.indexOf("현재 화면 힌트"));
	}

	private static ChatPromptBuilder builder(final String now) {
		return new ChatPromptBuilder(Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
	}

	private static AiChatRequest request(final Long projectId) {
		return new AiChatRequest("지난 대화", List.of(), "이번 주 일정 알려줘", null, projectId);
	}
}
