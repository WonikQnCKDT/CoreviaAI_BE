package org.wonik.coreviaai_be.domain.assistant.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.stereotype.Service;
import org.wonik.aiserver.domain.chat.api.AiChatAnswer;
import org.wonik.aiserver.domain.chat.api.AiChatRequest;
import org.wonik.aiserver.domain.chat.api.AssistantIntent;
import org.wonik.aiserver.domain.chat.service.LlmChatAnswerGenerator;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.ChatAgent;
import org.wonik.coreviaai_be.domain.aiagent.service.AgentProgressListener;
import org.wonik.coreviaai_be.domain.aiagent.service.AgentStage;
import org.wonik.coreviaai_be.domain.aiagent.service.AiAgentService;
import org.wonik.coreviaai_be.domain.aiagent.service.command.AgentMessage;
import org.wonik.coreviaai_be.domain.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentIntent;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentResult;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;
import org.wonik.coreviaai_be.domain.assistant.tool.DataToolRegistry;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 도구 호출로 답하는 AI Agent. 세션 테이블, SSE, Redis에는 접근하지 않고 제안만 돌려준다.
 * 읽기 도구가 근거를 못 찾으면 모델 문장 대신 정해진 안내를 돌려 없는 사실을 만들지 않는다.
 */
@Service
public class ToolCallingAiAgentService implements AiAgentService {

	static final String UNSUPPORTED_MESSAGE =
		"아직 연결되지 않은 조회입니다. 지식 허브와 내 노트 검색, 노트 저장 제안만 사용할 수 있습니다.";

	private final LlmChatAnswerGenerator answerGenerator;
	private final DataToolRegistry toolRegistry;
	private final Clock clock;

	public ToolCallingAiAgentService(
		final LlmChatAnswerGenerator answerGenerator,
		final DataToolRegistry toolRegistry,
		final Clock clock
	) {
		this.answerGenerator = answerGenerator;
		this.toolRegistry = toolRegistry;
		this.clock = clock;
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
		final AgentProgressListener progress = listener == null ? AgentProgressListener.NONE : listener;
		if (progress.isCancelled() || !clock.instant().isBefore(request.deadline())) {
			throw new CustomException(ErrorCode.AI_TIMEOUT);
		}
		notifyStage(progress, AgentStage.ANALYZING);
		final ToolCallCollector collector = new ToolCallCollector();
		final ToolExecutionContext context = new ToolExecutionContext(
			actor.userId(), request.sessionId(), request.pageContext(), collector);
		final AtomicBoolean generating = new AtomicBoolean();
		final AiChatAnswer generated = answerGenerator.generate(
			toChatRequest(request),
			(name, arguments) -> toolRegistry.execute(actor, context, name, arguments),
			request.deadline(),
			text -> {
				if (generating.compareAndSet(false, true)) {
					notifyStage(progress, AgentStage.GENERATING);
				}
				notifyDelta(progress, text);
			},
			new ChatAgent.ToolRoundListener() {
				@Override
				public void onTool(final String name) {
					notifyStage(progress, AgentToolNames.PROPOSE_NOTE_DRAFT.equals(name)
						? AgentStage.TOOL_EXECUTING
						: AgentStage.SEARCHING);
				}

				@Override
				public boolean isCancelled() {
					return progress.isCancelled();
				}
			});
		notifyStage(progress, AgentStage.VERIFYING);
		return toResult(generated, collector);
	}

	private AiChatRequest toChatRequest(final AgentRequest request) {
		final List<AiChatRequest.AiChatTurn> turns = new ArrayList<>();
		for (final AgentMessage message : request.recentMessages()) {
			turns.add(new AiChatRequest.AiChatTurn(
				message.role() == AgentMessage.Role.ASSISTANT ? "assistant" : "user",
				message.content()));
		}
		return new AiChatRequest(
			request.contextSummary(),
			turns,
			request.question(),
			request.pageContext().noteId(),
			request.pageContext().projectId(),
			toolRegistry.definitions());
	}

	private AgentResult toResult(final AiChatAnswer generated, final ToolCallCollector collector) {
		final AgentIntent intent = toIntent(generated.intent().intent());
		if (collector.pendingAction() != null) {
			final String answer = generated.text().isBlank()
				? "노트로 저장하려면 승인해 주세요."
				: generated.text();
			return AgentResult.needsConfirmation(intent, answer, true, collector.sources(), collector.pendingAction());
		}
		if (collector.notConnected() && !collector.searched()) {
			return AgentResult.unsupported(UNSUPPORTED_MESSAGE);
		}
		if (collector.searched() && collector.sources().isEmpty()) {
			return AgentResult.noEvidence(intent);
		}
		return AgentResult.answered(intent, generated.text(), true, collector.sources());
	}

	private static AgentIntent toIntent(final AssistantIntent intent) {
		return switch (intent) {
			case KB_SEARCH -> AgentIntent.KB_SEARCH;
			case NOTE_SEARCH -> AgentIntent.NOTE_SEARCH;
			case TASK_QUERY -> AgentIntent.TASK_QUERY;
			case CALENDAR_QUERY -> AgentIntent.CALENDAR_QUERY;
			case WORKLOG_QUERY -> AgentIntent.WORKLOG_SUMMARY;
			case SAVE_NOTE -> AgentIntent.SAVE_NOTE;
			case PROJECT_QUERY, GENERAL -> AgentIntent.COMPOSITE;
		};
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
