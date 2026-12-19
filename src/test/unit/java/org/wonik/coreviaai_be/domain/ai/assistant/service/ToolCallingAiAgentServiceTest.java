package org.wonik.coreviaai_be.domain.ai.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.Message;
import org.wonik.aiserver.domain.chat.service.ChatPromptBuilder;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.GovernedChatModel;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentMessage;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentPageContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentNavigation;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentOutcome;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentResult;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.config.AssistantToolSet;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.global.audit.AuditActor;

class ToolCallingAiAgentServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");
	private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final AuditActor ACTOR = new AuditActor(4L, "127.0.0.1");

	private final GovernedChatModel chatModel = mock(GovernedChatModel.class);
	private final AssistantToolSet toolSet = mock(AssistantToolSet.class);
	private final ToolCallingAiAgentService service = new ToolCallingAiAgentService(chatModel,
		new ChatPromptBuilder(CLOCK), toolSet,
		new AiLlmProperties("http://127.0.0.1:9", "model-a", "key", Duration.ofSeconds(1), Duration.ofSeconds(1),
			Duration.ofSeconds(2), 0, Duration.ofMillis(100), Duration.ofMillis(100)),
		CLOCK, new AssistantTextMasker(""));

	/** 가짜 모델은 도구를 부르지 않고 "답" 한 조각만 돌려준다. */
	@BeforeEach
	void answersWithText() {
		when(toolSet.callbacks()).thenReturn(List.of());
		doAnswer(invocation -> {
			final Consumer<String> onDelta = invocation.getArgument(7);
			onDelta.accept("답");
			return null;
		}).when(chatModel).streamWithTools(any(), any(), any(), any(), any(), any(), any(), any());
	}

	@Test
	@DisplayName("대화 요약과 최근 양쪽 발화, 현재 질문을 모델에 넘기기 전에 가린다")
	void masksConversation() {
		final AgentRequest request = new AgentRequest(1L, "연락처 user@example.invalid", "고객사: 가상업체",
			List.of(new AgentMessage(AgentMessage.Role.USER, "담당 가상담당자"),
				new AgentMessage(AgentMessage.Role.ASSISTANT, "공정명: 가상공정")),
			AgentPageContext.EMPTY, NOW.plusSeconds(60));

		service.answer(ACTOR, request, null);

		final ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
		final ArgumentCaptor<List<Message>> history = ArgumentCaptor.captor();
		final ArgumentCaptor<String> question = ArgumentCaptor.forClass(String.class);
		verify(chatModel).streamWithTools(system.capture(), history.capture(), question.capture(),
			any(), any(), any(), any(), any());
		assertThat(system.getValue()).contains("고객사: ****").doesNotContain("가상업체");
		assertThat(history.getValue()).extracting(Message::getText).containsExactly("담당 ****", "공정명: ****");
		assertThat(question.getValue()).isEqualTo("연락처 ****");
	}

	@Test
	@DisplayName("화면 정보가 없으면 도구 문맥에 빈 값(null)을 넣지 않는다(Spring AI는 null 값이 든 문맥을 거절한다)")
	void omitsMissingScreenValues() {
		service.answer(ACTOR, request(AgentPageContext.EMPTY), null);

		final Map<String, Object> context = capturedContext();
		assertThat(context).doesNotContainKeys(ToolContextKeys.NOTE_ID, ToolContextKeys.PROJECT_ID);
		assertThat(context.values()).doesNotContainNull();
		assertThat(context).containsEntry(ToolContextKeys.USER_ID, 4L).containsEntry(ToolContextKeys.SESSION_ID, 1L);
	}

	@Test
	@DisplayName("화면 정보가 있으면 노트·프로젝트 ID를 도구 문맥에 넣는다")
	void keepsScreenValues() {
		service.answer(ACTOR, request(new AgentPageContext(3L, 7L)), null);

		assertThat(capturedContext())
			.containsEntry(ToolContextKeys.NOTE_ID, 3L)
			.containsEntry(ToolContextKeys.PROJECT_ID, 7L);
	}

	@Test
	@DisplayName("이동 안내가 있으면 답변과 함께 돌려주고 안내를 그대로 담는다")
	void returnsNavigationWithAnswer() {
		modelNavigates("리스크 보고서 탭으로 이동합니다.", false);

		final AgentResult result = service.answer(ACTOR, request(new AgentPageContext(null, 7L)), null);

		assertThat(result.outcome()).isEqualTo(AgentOutcome.ANSWERED);
		assertThat(result.answer()).isEqualTo("리스크 보고서 탭으로 이동합니다.");
		assertThat(result.navigation()).isEqualTo(AgentNavigation.riskReport(7L));
	}

	@Test
	@DisplayName("조회했음이 표시되고 출처가 없어도 이동 안내가 있으면 관련 문서 없음으로 바꾸지 않는다")
	void navigationBeatsNoEvidence() {
		modelNavigates("보고서 탭으로 이동합니다.", true);

		final AgentResult result = service.answer(ACTOR, request(new AgentPageContext(null, 7L)), null);

		assertThat(result.outcome()).isEqualTo(AgentOutcome.ANSWERED);
		assertThat(result.answer()).isNotEqualTo(AgentResult.NO_EVIDENCE_MESSAGE);
		assertThat(result.navigation()).isNotNull();
	}

	@Test
	@DisplayName("모델이 문장을 쓰지 않아도 이동 안내가 있으면 정해진 안내 문구로 돌려준다")
	void navigationUsesFallbackMessage() {
		modelNavigates("", false);

		final AgentResult result = service.answer(ACTOR, request(new AgentPageContext(null, 7L)), null);

		assertThat(result.answer()).isEqualTo(ToolCallingAiAgentService.NAVIGATION_MESSAGE);
		assertThat(result.navigation()).isEqualTo(AgentNavigation.riskReport(7L));
	}

	@Test
	@DisplayName("이동 안내가 없으면 결과의 navigation은 null이다")
	void noNavigationByDefault() {
		final AgentResult result = service.answer(ACTOR, request(AgentPageContext.EMPTY), null);

		assertThat(result.navigation()).isNull();
	}

	/** 가짜 모델이 도구처럼 수집함에 이동 안내를 담고 글 조각을 돌려준다. 글이 비면 조각을 보내지 않는다. */
	private void modelNavigates(final String text, final boolean alsoSearched) {
		doAnswer(invocation -> {
			final Map<String, Object> context = invocation.getArgument(5);
			final ToolCallCollector collector = (ToolCallCollector) context.get(ToolContextKeys.COLLECTOR);
			if (alsoSearched) {
				collector.markSearched();
			}
			collector.navigate(AgentNavigation.riskReport(7L));
			final Consumer<String> onDelta = invocation.getArgument(7);
			if (!text.isEmpty()) {
				onDelta.accept(text);
			}
			return null;
		}).when(chatModel).streamWithTools(any(), any(), any(), any(), any(), any(), any(), any());
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> capturedContext() {
		final ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
		verify(chatModel).streamWithTools(any(), any(), any(), any(), any(), captor.capture(), any(), any());
		return captor.getValue();
	}

	private static AgentRequest request(final AgentPageContext page) {
		return new AgentRequest(1L, "이번 주 내 일정 알려줘", null, List.of(), page, NOW.plusSeconds(60));
	}
}
