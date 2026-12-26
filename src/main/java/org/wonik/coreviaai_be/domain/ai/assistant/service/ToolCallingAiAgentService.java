package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;
import org.wonik.aiserver.domain.chat.api.AiChatRequest;
import org.wonik.aiserver.domain.chat.api.AssistantIntent;
import org.wonik.aiserver.domain.chat.api.IntentDecision;
import org.wonik.aiserver.domain.chat.service.ChatPromptBuilder;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.GovernedChatModel;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AgentProgressListener;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AgentStage;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AiAgentService;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentMessage;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentIntent;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentResult;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.config.AssistantToolSet;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.EmphasisMarkFilter;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 챗봇 요청에 도구 목록과 사용자 문맥을 붙여 {@link GovernedChatModel}에 넘긴다.
 * 모델 호출과 도구 반복은 그쪽이 한다. 세션 테이블, SSE, Redis에는 접근하지 않고 제안만 돌려준다.
 * 읽기 도구가 근거를 못 찾으면 모델 문장 대신 정해진 안내를 돌려 없는 사실을 만들지 않는다.
 */
@Service
public class ToolCallingAiAgentService implements AiAgentService {

	static final String UNSUPPORTED_MESSAGE =
		"아직 연결되지 않은 조회입니다. 지식 허브와 내 노트 검색, 노트 저장 제안만 사용할 수 있습니다.";
	/** 모델이 안내 문장을 쓰지 않았을 때 이동 안내와 함께 보여 주는 문구 */
	static final String NAVIGATION_MESSAGE = "리스크 보고서 탭으로 이동합니다.";

	private final GovernedChatModel chatModel;
	private final ChatPromptBuilder promptBuilder;
	private final AssistantToolSet toolSet;
	private final AiLlmProperties llmProperties;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public ToolCallingAiAgentService(
		final GovernedChatModel chatModel,
		final ChatPromptBuilder promptBuilder,
		final AssistantToolSet toolSet,
		final AiLlmProperties llmProperties,
		final Clock clock,
		final AssistantTextMasker masker
	) {
		this.chatModel = chatModel;
		this.promptBuilder = promptBuilder;
		this.toolSet = toolSet;
		this.llmProperties = llmProperties;
		this.clock = clock;
		this.masker = masker;
	}

	@Override
	public AgentResult answer(
		final AuditActor actor,
		final AgentRequest request,
		final AgentProgressListener listener
	) {
		if (actor == null || actor.userId() == null) {
			throw new CustomException(ErrorCode.UNAUTHORIZED);
		}
		if (!llmProperties.isConfigured()) {
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}
		final AgentProgressListener progress = listener == null ? AgentProgressListener.NONE : listener;
		if (progress.isCancelled() || !clock.instant().isBefore(request.deadline())) {
			throw new CustomException(ErrorCode.AI_TIMEOUT);
		}
		notifyStage(progress, AgentStage.ANALYZING);
		final ToolCallCollector collector = new ToolCallCollector();
		final List<String> toolNames = new ArrayList<>();
		final AiChatRequest chatRequest = toChatRequest(request);
		final AtomicBoolean generating = new AtomicBoolean();
		final StringBuilder answer = new StringBuilder();
		final EmphasisMarkFilter emphasis = new EmphasisMarkFilter();
		final Duration remaining = Duration.between(clock.instant(), request.deadline());
		try {
			chatModel.streamWithTools(
				promptBuilder.systemText(chatRequest),
				promptBuilder.history(chatRequest),
				chatRequest.question().strip(),
				AiFeature.CHAT_ASSISTANT,
				toolSet.callbacks(),
				toolContext(actor, request, collector, name -> {
					toolNames.add(name);
					notifyStage(progress, AgentToolNames.PROPOSE_NOTE_DRAFT.equals(name)
						? AgentStage.TOOL_EXECUTING
						: AgentStage.SEARCHING);
				}),
				remaining,
				text -> appendDelta(progress, generating, answer, emphasis.accept(text), request));
		} catch (RuntimeException exception) {
			throw unwrap(exception);
		}
		final String rest = emphasis.finish();
		if (!rest.isEmpty()) {
			answer.append(rest);
			notifyDelta(progress, rest);
		}
		notifyStage(progress, AgentStage.VERIFYING);
		return toResult(answer.toString().strip(), decide(toolNames), collector);
	}

	private AiChatRequest toChatRequest(final AgentRequest request) {
		final List<AiChatRequest.AiChatTurn> turns = new ArrayList<>();
		for (final AgentMessage message : request.recentMessages()) {
			turns.add(new AiChatRequest.AiChatTurn(
				message.role() == AgentMessage.Role.ASSISTANT ? "assistant" : "user",
				masker.mask(message.content())));
		}
		return new AiChatRequest(
			masker.mask(request.contextSummary()),
			turns,
			masker.mask(request.question()),
			request.pageContext().noteId(),
			request.pageContext().projectId());
	}

	private Map<String, Object> toolContext(
		final AuditActor actor,
		final AgentRequest request,
		final ToolCallCollector collector,
		final Consumer<String> progress
	) {
		final Map<String, Object> context = new HashMap<>();
		context.put(ToolContextKeys.USER_ID, actor.userId());
		context.put(ToolContextKeys.SESSION_ID, request.sessionId());
		// Spring AI는 null 값이 든 도구 문맥을 모델 호출 전에 거절한다. 화면 값은 있을 때만 넣고, 도구는 없으면 null로 읽는다.
		if (request.pageContext().noteId() != null) {
			context.put(ToolContextKeys.NOTE_ID, request.pageContext().noteId());
		}
		if (request.pageContext().projectId() != null) {
			context.put(ToolContextKeys.PROJECT_ID, request.pageContext().projectId());
		}
		context.put(ToolContextKeys.COLLECTOR, collector);
		context.put(ToolContextKeys.ACTOR, actor);
		context.put(ToolContextKeys.SEEN_CALLS, new HashSet<String>());
		context.put(ToolContextKeys.PROGRESS, progress);
		return context;
	}

	private void appendDelta(
		final AgentProgressListener progress,
		final AtomicBoolean generating,
		final StringBuilder answer,
		final String text,
		final AgentRequest request
	) {
		if (progress.isCancelled() || !clock.instant().isBefore(request.deadline())) {
			throw new CustomException(ErrorCode.AI_TIMEOUT);
		}
		if (text == null || text.isEmpty()) {
			return;
		}
		if (generating.compareAndSet(false, true)) {
			notifyStage(progress, AgentStage.GENERATING);
		}
		answer.append(text);
		notifyDelta(progress, text);
	}

	private AgentResult toResult(final String text, final IntentDecision decision, final ToolCallCollector collector) {
		final AgentIntent intent = toIntent(decision.intent());
		if (collector.pendingAction() != null) {
			final String answer = text.isBlank() ? "노트로 저장하려면 승인해 주세요." : text;
			return AgentResult.needsConfirmation(intent, answer, true, collector.sources(), collector.pendingAction());
		}
		if (collector.navigation() != null) {
			// 이동 안내가 있으면 출처가 없어도 "관련 문서 없음"으로 바꾸지 않고, 모델이 쓴 안내 문장과 함께 돌려준다.
			final String answer = text.isBlank() ? NAVIGATION_MESSAGE : text;
			return AgentResult.answered(intent, answer, true, collector.sources(), collector.navigation());
		}
		if (collector.notConnected() && !collector.searched()) {
			return AgentResult.unsupported(UNSUPPORTED_MESSAGE);
		}
		if (collector.searched() && collector.sources().isEmpty()) {
			return AgentResult.noEvidence(intent);
		}
		if (text.isBlank()) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		return AgentResult.answered(intent, text, true, collector.sources());
	}

	private static IntentDecision decide(final List<String> toolNames) {
		AssistantIntent intent = AssistantIntent.GENERAL;
		String toolName = null;
		for (final String name : toolNames) {
			toolName = name;
			intent = switch (name) {
				case AgentToolNames.SEARCH_KNOWLEDGE -> AssistantIntent.KB_SEARCH;
				case AgentToolNames.SEARCH_NOTES -> AssistantIntent.NOTE_SEARCH;
				case AgentToolNames.SEARCH_PROJECT_NOTES -> AssistantIntent.NOTE_SEARCH;
				case AgentToolNames.SEARCH_TASKS -> AssistantIntent.TASK_QUERY;
				case AgentToolNames.SEARCH_CALENDAR -> AssistantIntent.CALENDAR_QUERY;
				case AgentToolNames.SEARCH_WORKLOGS -> AssistantIntent.WORKLOG_QUERY;
				case AgentToolNames.SEARCH_PROJECTS -> AssistantIntent.PROJECT_QUERY;
				case AgentToolNames.SEARCH_MEETINGS -> AssistantIntent.MEETING_QUERY;
				case AgentToolNames.READ_DOCUMENT -> AssistantIntent.DOCUMENT_READ;
				case AgentToolNames.GET_PROJECT_STATUS -> AssistantIntent.PROJECT_QUERY;
				case AgentToolNames.GET_PROJECT_RISKS -> AssistantIntent.PROJECT_QUERY;
				case AgentToolNames.GET_RISK_RECOMMENDATIONS -> AssistantIntent.PROJECT_QUERY;
				case AgentToolNames.OPEN_RISK_REPORT -> AssistantIntent.PROJECT_QUERY;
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

	private static AgentIntent toIntent(final AssistantIntent intent) {
		return switch (intent) {
			case KB_SEARCH -> AgentIntent.KB_SEARCH;
			case NOTE_SEARCH -> AgentIntent.NOTE_SEARCH;
			case TASK_QUERY -> AgentIntent.TASK_QUERY;
			case CALENDAR_QUERY -> AgentIntent.CALENDAR_QUERY;
			case WORKLOG_QUERY -> AgentIntent.WORKLOG_SUMMARY;
			case SAVE_NOTE -> AgentIntent.SAVE_NOTE;
			case PROJECT_QUERY, MEETING_QUERY, DOCUMENT_READ, GENERAL -> AgentIntent.COMPOSITE;
		};
	}

	private static RuntimeException unwrap(final RuntimeException exception) {
		Throwable current = exception;
		while (current != null) {
			if (current instanceof CustomException custom) {
				return custom;
			}
			if (current instanceof TimeoutException) {
				return new CustomException(ErrorCode.AI_TIMEOUT, current);
			}
			current = current.getCause();
		}
		return exception;
	}

	private static void notifyStage(final AgentProgressListener listener, final AgentStage stage) {
		try {
			listener.onStage(stage);
		} catch (RuntimeException ignored) {
			// 진행 알림 실패는 답변 생성을 멈추지 않는다.
		}
	}

	private static void notifyDelta(final AgentProgressListener listener, final String text) {
		try {
			listener.onAnswerDelta(text);
		} catch (RuntimeException ignored) {
			// 글자 조각 전송 실패는 최종 답 저장을 멈추지 않는다.
		}
	}
}