package org.wonik.coreviaai_be.domain.assistant.service;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import org.wonik.aiserver.domain.chat.policy.ChatTokenEstimator;
import org.wonik.aiserver.domain.chat.service.ChatContextCompressor;
import org.wonik.aiserver.domain.chat.service.ChatPromptBuilder;
import org.wonik.aiserver.domain.chat.service.ChatPromptBuilder.DialogueMessage;

import org.wonik.coreviaai_be.domain.assistant.entity.ChatContext;
import org.wonik.coreviaai_be.domain.assistant.entity.ChatMessage;
import org.wonik.coreviaai_be.domain.assistant.entity.ChatMessageRole;
import org.wonik.coreviaai_be.domain.assistant.policy.ChatContextSelector;
import org.wonik.coreviaai_be.domain.assistant.policy.ChatPolicy;
import org.wonik.coreviaai_be.domain.assistant.repository.ChatMessageRepository;

import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 챗봇의 대화 컨텍스트 압축 및 프롬프트 구성. */
@Service
@RequiredArgsConstructor
public class ChatConversationService {

    private static final int MAX_CONTEXT_MESSAGES = 200;

    private final ChatSessionService chatSessionService;
    private final ChatContextService chatContextService;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatContextSelector chatContextSelector;
    private final ChatContextCompressor chatContextCompressor;
    private final ChatPromptBuilder chatPromptBuilder;
    private final ChatTokenEstimator chatTokenEstimator;
    private final ChatPolicy chatPolicy;

    public String preparePrompt(
            final AuditActor actor,
            final Long sessionId,
            final Long currentMessageId
    ) {
        chatSessionService.getOwnedSession(actor, sessionId);

        // 현재 질문이 해당 세션의 사용자 메시지인지 확인한다.
        final ChatMessage currentMessage = chatMessageRepository
                .findById(currentMessageId)
                .filter(message ->
                        sessionId.equals(message.getSessionId()))
                .filter(message ->
                        message.getRole() == ChatMessageRole.USER)
                .orElseThrow(() ->
                        new CustomException(ErrorCode.NOT_FOUND));

        final String question = currentMessage.getContent();

        // 기존 컨텍스트 요약과 마지막 압축 위치를 조회한다.
        final ChatContext context = chatContextService
                .getContext(actor, sessionId)
                .orElse(null);

        String summary = context == null
                ? ""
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

        // 이미 압축된 메시지와 현재 질문은 조회 대상에서 제외한다.
        final List<ChatMessage> messages = chatMessageRepository
                .findBySessionIdAndIdGreaterThanAndIdLessThanOrderByIdAsc(
                        sessionId,
                        boundary,
                        currentMessageId,
                        PageRequest.of(0, MAX_CONTEXT_MESSAGES + 1)
                );

        // 조회 상한을 초과한 대화를 조용히 누락하지 않는다.
        if (messages.size() > MAX_CONTEXT_MESSAGES) {
            throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
        }

        // 압축 대상과 최근 원문을 구분한다.
        final ChatContextSelector.Selection selection =
                chatContextSelector.select(
                        summary,
                        messages,
                        question
                );

        if (selection.requiresBudgetReduction()) {
            throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
        }

        List<ChatMessage> recentMessages = selection.recentMessages();

        // 필요할 때만 컨텍스트 압축을 실행한다.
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

            // 압축 결과를 적용한 최종 프롬프트를 먼저 검증한다.
            final String candidatePrompt = buildPrompt(
                    compressedSummary,
                    recentMessages,
                    question
            );

            validateBudget(candidatePrompt);

            final Long lastMessageId =
                    targets.get(targets.size() - 1).getId();

            // 검증된 압축 결과만 DB에 저장한다.
            chatContextService.saveSummary(
                    actor,
                    sessionId,
                    compressedSummary,
                    lastMessageId,
                    previousBoundary
            );

            summary = compressedSummary;
        }

        final String prompt = buildPrompt(
                summary,
                recentMessages,
                question
        );

        validateBudget(prompt);

        return prompt;
    }

    private String buildPrompt(
            final String summary,
            final List<ChatMessage> messages,
            final String question
    ) {
        final List<DialogueMessage> dialogue = messages.stream()
                .map(message -> new DialogueMessage(
                        message.getRole().name(),
                        message.getContent()
                ))
                .toList();

        return chatPromptBuilder.build(
                summary,
                dialogue,
                question
        );
    }

    private void validateBudget(final String prompt) {
        if (chatTokenEstimator.estimateText(prompt)
                > chatPolicy.getContextTokenBudget()) {
            throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
        }
    }
}