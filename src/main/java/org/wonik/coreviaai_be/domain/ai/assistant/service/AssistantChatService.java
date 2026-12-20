package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AgentProgressListener;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AgentStage;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AiAgentService;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentMessage;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentPageContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentNavigation;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentResult;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.assistant.action.PendingAction;
import org.wonik.coreviaai_be.domain.ai.assistant.action.PendingActionConfirmService;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessageRole;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatSession;
import org.wonik.coreviaai_be.domain.ai.assistant.lock.ChatRequestLock;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.ChatDeadlinePolicy;
import org.wonik.coreviaai_be.domain.ai.assistant.service.result.ChatConversationResult;
import org.wonik.coreviaai_be.domain.ai.assistant.sse.ChatProgressStage;
import org.wonik.coreviaai_be.domain.ai.assistant.sse.ChatSseEventType;
import org.wonik.coreviaai_be.domain.ai.assistant.sse.ChatSsePayload;
import org.wonik.coreviaai_be.domain.ai.assistant.sse.ChatSseStream;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 세션 소유권, 대화 저장, 제한 시간, SSE, 승인 대기 보관을 맡고 Agent에는 질문만 넘긴다. */
@Service
public class AssistantChatService {

	private final ChatSessionService chatSessionService;
	private final ChatMessageService chatMessageService;
	private final ChatConversationService chatConversationService;
	private final ChatRequestExecutor chatRequestExecutor;
	private final ChatDeadlinePolicy chatDeadlinePolicy;
	private final ChatRequestLock chatRequestLock;
	private final AiAgentService aiAgentService;
	private final PendingActionConfirmService pendingActionConfirmService;
	private final AuditLogger auditLogger;
	private final TransactionTemplate transactionTemplate;

	public AssistantChatService(
		final ChatSessionService chatSessionService,
		final ChatMessageService chatMessageService,
		final ChatConversationService chatConversationService,
		final ChatRequestExecutor chatRequestExecutor,
		final ChatDeadlinePolicy chatDeadlinePolicy,
		final ChatRequestLock chatRequestLock,
		final AiAgentService aiAgentService,
		final PendingActionConfirmService pendingActionConfirmService,
		final AuditLogger auditLogger,
		final TransactionTemplate transactionTemplate
	) {
		this.chatSessionService = chatSessionService;
		this.chatMessageService = chatMessageService;
		this.chatConversationService = chatConversationService;
		this.chatRequestExecutor = chatRequestExecutor;
		this.chatDeadlinePolicy = chatDeadlinePolicy;
		this.chatRequestLock = chatRequestLock;
		this.aiAgentService = aiAgentService;
		this.pendingActionConfirmService = pendingActionConfirmService;
		this.auditLogger = auditLogger;
		this.transactionTemplate = transactionTemplate;
	}

	public SseEmitter ask(
		final AuditActor actor,
		final String question,
		final Long currentNoteId,
		final Long currentProjectId
	) {
		if (actor == null || actor.userId() == null) {
			throw new CustomException(ErrorCode.UNAUTHORIZED);
		}
		final ChatSession session = chatSessionService.getOrCreateSession(actor);
		final String lockToken = UUID.randomUUID().toString();
		final Duration lockTtl = chatDeadlinePolicy.getRequestTimeout().plusSeconds(5);
		final ChatSseStream stream = new ChatSseStream(lockTtl.toMillis());
		if (!chatRequestLock.tryAcquire(session.getId(), lockToken, lockTtl)) {
			stream.send(ChatSseEventType.ERROR, errorPayload(ErrorCode.CHAT_REQUEST_IN_PROGRESS));
			stream.complete();
			return stream.getEmitter();
		}
		final var userMessage = chatMessageService.saveUserMessage(actor, session.getId(), question.strip());
		final Instant deadline = chatDeadlinePolicy.createDeadline();
		final String requestId = UUID.randomUUID().toString();
		stream.send(ChatSseEventType.START, new ChatSsePayload.Start(requestId, session.getId(), userMessage.getId()));
		final boolean accepted = chatRequestExecutor.submit(stream, deadline, () -> {
			try {
				answer(actor, session.getId(), userMessage.getId(), question.strip(), currentNoteId, currentProjectId,
					deadline, requestId, stream);
			} finally {
				chatRequestLock.release(session.getId(), lockToken);
			}
		});
		if (!accepted) {
			chatRequestLock.release(session.getId(), lockToken);
		}
		return stream.getEmitter();
	}

	private void answer(
		final AuditActor actor,
		final Long sessionId,
		final Long userMessageId,
		final String question,
		final Long currentNoteId,
		final Long currentProjectId,
		final Instant deadline,
		final String requestId,
		final ChatSseStream stream
	) {
		stream.send(ChatSseEventType.PROGRESS, progress(ChatProgressStage.PREPARING));
		final ChatConversationResult prepared = chatConversationService.prepareConversation(actor, sessionId, userMessageId);
		if (prepared == null) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		final AgentResult result = aiAgentService.answer(
			actor,
			new AgentRequest(
				sessionId,
				prepared.question(),
				prepared.contextSummary(),
				toMessages(prepared),
				new AgentPageContext(currentNoteId, currentProjectId),
				deadline),
			listener(stream));
		chatMessageService.saveAssistantMessage(actor, sessionId, result.answer());
		chatSessionService.touchSession(actor, sessionId);
		ChatSsePayload.PendingActionRef pending = null;
		if (result.pendingAction() != null) {
			final String actionId = UUID.randomUUID().toString();
			pendingActionConfirmService.remember(new PendingAction(
				actionId, actor.userId(), sessionId, result.pendingAction()));
			pending = new ChatSsePayload.PendingActionRef(
				actionId, result.pendingAction().type().name(), result.pendingAction().title());
		}
		recordAudit(actor, question.length(), result.outcome().name());
		stream.send(ChatSseEventType.RESULT, new ChatSsePayload.Result(
			result.outcome().name(),
			result.answer(),
			result.aiGenerated(),
			result.intent().name(),
			toSources(result.sources()),
			pending,
			toNavigation(result.navigation())));
		stream.send(ChatSseEventType.DONE, new ChatSsePayload.Done(requestId, sessionId));
	}

	private static List<AgentMessage> toMessages(final ChatConversationResult prepared) {
		final List<AgentMessage> messages = new ArrayList<>();
		for (final ChatConversationResult.DialogueMessage message : prepared.recentMessages()) {
			if (message.content() == null || message.content().isBlank()) {
				continue;
			}
			messages.add(new AgentMessage(
				message.role() == ChatMessageRole.ASSISTANT ? AgentMessage.Role.ASSISTANT : AgentMessage.Role.USER,
				message.content()));
		}
		return messages;
	}

	private static List<ChatSsePayload.Source> toSources(final List<AgentSource> sources) {
		final List<ChatSsePayload.Source> mapped = new ArrayList<>();
		for (final AgentSource source : sources) {
			mapped.add(new ChatSsePayload.Source(source.type().name(), source.sourceId(), source.title()));
		}
		return mapped;
	}

	private static ChatSsePayload.Navigation toNavigation(final AgentNavigation navigation) {
		if (navigation == null) {
			return null;
		}
		return new ChatSsePayload.Navigation(navigation.target().name(), navigation.projectId());
	}

	private static AgentProgressListener listener(final ChatSseStream stream) {
		return new AgentProgressListener() {
			@Override
			public void onStage(final AgentStage stage) {
				final ChatProgressStage progress = switch (stage) {
					case ANALYZING -> ChatProgressStage.ANALYZING;
					case SEARCHING -> ChatProgressStage.SEARCHING;
					case TOOL_EXECUTING -> ChatProgressStage.TOOL_EXECUTING;
					case GENERATING -> ChatProgressStage.GENERATING;
					case VERIFYING -> ChatProgressStage.VERIFYING;
				};
				stream.send(ChatSseEventType.PROGRESS, AssistantChatService.progress(progress));
			}

			@Override
			public void onAnswerDelta(final String text) {
				if (text != null && !text.isEmpty()) {
					stream.send(ChatSseEventType.DELTA, new ChatSsePayload.Delta(text));
				}
			}
		};
	}

	private static ChatSsePayload.Progress progress(final ChatProgressStage stage) {
		return new ChatSsePayload.Progress(stage, stage.getMessage());
	}

	private static ChatSsePayload.Error errorPayload(final ErrorCode errorCode) {
		return new ChatSsePayload.Error(errorCode.name(), errorCode.getMessage());
	}

	private void recordAudit(final AuditActor actor, final int questionLength, final String outcome) {
		transactionTemplate.executeWithoutResult(status -> auditLogger.record(
			actor,
			AuditAction.AI_ASSISTANT_REQUESTED,
			AuditTargetType.USER,
			actor.userId(),
			AuditChanges.create().value("questionLength", questionLength).value("outcome", outcome)));
	}
}
