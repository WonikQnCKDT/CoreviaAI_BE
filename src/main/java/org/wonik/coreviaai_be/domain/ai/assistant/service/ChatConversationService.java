package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import org.wonik.aiserver.domain.chat.policy.ChatTokenEstimator;
import org.wonik.aiserver.domain.chat.service.ChatContextCompressor;

import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatContext;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessage;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessageRole;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.ChatContextSelector;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.ChatPolicy;
import org.wonik.coreviaai_be.domain.ai.assistant.repository.ChatMessageRepository;
import org.wonik.coreviaai_be.domain.ai.assistant.service.result.ChatConversationResult;
import org.wonik.coreviaai_be.domain.ai.assistant.service.result.ChatConversationResult.DialogueMessage;

import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 챗봇의 대화 컨텍스트 압축 및 Agent 전달 정보 구성. */
@Service
@RequiredArgsConstructor
public class ChatConversationService {

    private static final int MAX_CONTEXT_MESSAGES = 200;

    private final ChatSessionService chatSessionService;
    private final ChatContextService chatContextService;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatContextSelector chatContextSelector;
    private final ChatContextCompressor chatContextCompressor;
    private final ChatTokenEstimator chatTokenEstimator;
    private final ChatPolicy chatPolicy;

    public ChatConversationResult prepareConversation(
            final AuditActor actor,
            final Long sessionId,
            final Long currentMessageId
    ) {
        // 세션 소유권 확인
        chatSessionService.getOwnedSession(actor, sessionId);

        // 현재 질문 조회 및 세션 소속 확인
        final ChatMessage currentMessage = chatMessageRepository
                .findById(currentMessageId)
                .filter(message ->
                        sessionId.equals(message.getSessionId()))
                .filter(message ->
                        message.getRole() == ChatMessageRole.USER)
                .orElseThrow(() ->
                        new CustomException(ErrorCode.NOT_FOUND));

        final String question = currentMessage.getContent();

        // 이전 컨텍스트 요약 및 압축 위치 조회
        final ChatContext context = chatContextService
                .getContext(actor, sessionId)
                .orElse(null);

        String summary = context == null
                ? null
                : context.getContextSummary();

        final Long previousBoundary = context == null
                ? null
                : context.getLastSummarizedMessageId();

        final long boundary = previousBoundary == null
                ? 0L
                : previousBoundary;

        if (boundary >= currentMessageId) {
            throw new CustomException(
                    ErrorCode.CONCURRENT_MODIFICATION
            );
        }

        // 기존 압축 메시지 및 현재 질문 제외
        final List<ChatMessage> messages = chatMessageRepository
                .findBySessionIdAndIdGreaterThanAndIdLessThanOrderByIdAsc(
                        sessionId,
                        boundary,
                        currentMessageId,
                        PageRequest.of(0, MAX_CONTEXT_MESSAGES + 1)
                );

        if (messages.size() > MAX_CONTEXT_MESSAGES) {
            throw new CustomException(
                    ErrorCode.AI_GENERATION_FAILED
            );
        }

        // 토큰 예산 및 최근 대화 유지 기준 적용
        final ChatContextSelector.Selection selection =
                chatContextSelector.select(
                        summary,
                        messages,
                        question
                );

        if (selection.requiresBudgetReduction()) {
            throw new CustomException(
                    ErrorCode.AI_GENERATION_FAILED
            );
        }

        final List<ChatMessage> recentMessages =
                selection.recentMessages();

        // 필요한 경우 이전 대화 압축
        if (selection.needsCompression()) {

            final List<ChatMessage> targets =
                    selection.messagesToCompress();

            final StringBuilder dialogue = new StringBuilder();

            for (final ChatMessage message : targets) {
                dialogue.append(message.getRole().name())
                        .append(": ")
                        .append(message.getContent())
                        .append("\n");
            }

            final String compressedSummary =
                    chatContextCompressor.compress(
                            summary,
                            dialogue.toString()
                    );

            // 압축된 대화 정보의 토큰 예산 검증
            validateBudget(
                    compressedSummary,
                    recentMessages,
                    question
            );

            final Long lastMessageId =
                    targets.get(targets.size() - 1).getId();

            // 검증을 통과한 요약만 저장
            chatContextService.saveSummary(
                    actor,
                    sessionId,
                    compressedSummary,
                    lastMessageId,
                    previousBoundary
            );

            summary = compressedSummary;
        }

        // 최종 대화 정보 토큰 예산 검사
        validateBudget(
                summary,
                recentMessages,
                question
        );

        // 이전 대화 원문을 전달용 객체로 변환
        final List<DialogueMessage> dialogueMessages =
                recentMessages.stream()
                        .map(message -> new DialogueMessage(
                                message.getRole(),
                                message.getContent()
                        ))
                        .toList();

        // 프롬프트 문자열 대신 구조화된 대화 정보 반환
        return new ChatConversationResult(
                summary,
                dialogueMessages,
                question
        );
    }

    /** Agent에 전달할 대화 정보의 크기를 검증한다. */
    private void validateBudget(
            final String summary,
            final List<ChatMessage> messages,
            final String question
    ) {
        long estimatedTokens =
                chatTokenEstimator.estimateText(summary);

        estimatedTokens +=
                chatTokenEstimator.estimateMessage(question);

        for (final ChatMessage message : messages) {
            estimatedTokens +=
                    chatTokenEstimator.estimateMessage(
                            message.getContent()
                    );
        }

        if (estimatedTokens
                > chatPolicy.getContextTokenBudget()) {
            throw new CustomException(
                    ErrorCode.AI_GENERATION_FAILED
            );
        }
    }
}
