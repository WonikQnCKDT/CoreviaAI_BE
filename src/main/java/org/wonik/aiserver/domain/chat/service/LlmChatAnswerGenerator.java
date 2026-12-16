package org.wonik.aiserver.domain.chat.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.chat.api.AiChatAnswer;
import org.wonik.aiserver.domain.chat.api.AiChatRequest;
import org.wonik.aiserver.domain.chat.api.AssistantIntent;
import org.wonik.aiserver.domain.chat.api.IntentDecision;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.tool.AgentToolExecutor;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.ChatAgent;
import org.wonik.aiserver.llm.tool.LlmCompletion;
import org.wonik.aiserver.llm.tool.LlmDeltaListener;

/** 프롬프트를 만들고 도구 호출 루프의 마지막 글자 답을 돌려준다. */
@Component
public class LlmChatAnswerGenerator {

	private final ChatPromptBuilder promptBuilder;
	private final ChatAgent chatAgent;

	public LlmChatAnswerGenerator(final ChatPromptBuilder promptBuilder, final ChatAgent chatAgent) {
		this.promptBuilder = promptBuilder;
		this.chatAgent = chatAgent;
	}

	public AiChatAnswer generate(
		final AiChatRequest request,
		final AgentToolExecutor executor,
		final Instant deadline,
		final LlmDeltaListener deltaListener,
		final ChatAgent.ToolRoundListener roundListener
	) {
		final List<String> toolNames = new ArrayList<>();
		final LlmCompletion completion = chatAgent.run(
			AiFeature.CHAT_ASSISTANT,
			promptBuilder.build(request),
			request.tools(),
			executor,
			deadline,
			deltaListener,
			new ChatAgent.ToolRoundListener() {
				@Override
				public void onTool(final String name) {
					toolNames.add(name);
					if (roundListener != null) {
						roundListener.onTool(name);
					}
				}

				@Override
				public boolean isCancelled() {
					return roundListener != null && roundListener.isCancelled();
				}
			});
		return new AiChatAnswer(completion.content().strip(), decide(toolNames));
	}

	private static IntentDecision decide(final List<String> toolNames) {
		AssistantIntent intent = AssistantIntent.GENERAL;
		String toolName = null;
		for (final String name : toolNames) {
			toolName = name;
			intent = switch (name) {
				case AgentToolNames.SEARCH_KNOWLEDGE -> AssistantIntent.KB_SEARCH;
				case AgentToolNames.SEARCH_NOTES -> AssistantIntent.NOTE_SEARCH;
				case AgentToolNames.SEARCH_TASKS -> AssistantIntent.TASK_QUERY;
				case AgentToolNames.SEARCH_CALENDAR -> AssistantIntent.CALENDAR_QUERY;
				case AgentToolNames.SEARCH_WORKLOGS -> AssistantIntent.WORKLOG_QUERY;
				case AgentToolNames.SEARCH_PROJECTS -> AssistantIntent.PROJECT_QUERY;
				case AgentToolNames.PROPOSE_NOTE_DRAFT -> AssistantIntent.SAVE_NOTE;
				default -> intent;
			};
		}
		if (toolNames.contains(AgentToolNames.PROPOSE_NOTE_DRAFT)) {
			intent = AssistantIntent.SAVE_NOTE;
			toolName = AgentToolNames.PROPOSE_NOTE_DRAFT;
		}
		return new IntentDecision(intent, toolName);
	}
}
