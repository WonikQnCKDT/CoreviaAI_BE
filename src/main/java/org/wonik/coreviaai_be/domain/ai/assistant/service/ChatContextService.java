package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatContext;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessage;
import org.wonik.coreviaai_be.domain.ai.assistant.repository.ChatContextRepository;
import org.wonik.coreviaai_be.domain.ai.assistant.repository.ChatMessageRepository;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 세션별 컨텍스트 조회 및 압축 결과 관리. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatContextService {

    private final ChatSessionService chatSessionService;
    private final ChatContextRepository chatContextRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /** 기존 컨텍스트 요약을 조회한다. */
    public Optional<ChatContext> getContext(
            final AuditActor actor,
            final Long sessionId
    ) {
        chatSessionService.getOwnedSession(actor, sessionId);

        return chatContextRepository.findById(sessionId);
    }

    /** 압축 성공 결과와 마지막 압축 위치를 함께 저장한다. */
    @Transactional
    public ChatContext saveSummary(
            final AuditActor actor,
            final Long sessionId,
            final String summary,
            final Long lastSummarizedMessageId,
            final Long expectedPreviousMessageId
    ) {
        chatSessionService.getOwnedSession(actor, sessionId);

        if (summary == null || summary.isBlank()
                || lastSummarizedMessageId == null) {
            throw new IllegalArgumentException("Invalid chat summary");
        }

        // 압축 결과 저장 과정에서만 사용자 단위 잠금을 적용한다.
        userRepository.findByIdForUpdate(actor.userId())
                .orElseThrow(() ->
                        new CustomException(ErrorCode.USER_NOT_FOUND));

        // 압축 대상 메시지가 해당 세션에 속하는지 확인한다.
        final ChatMessage boundaryMessage = chatMessageRepository
                .findById(lastSummarizedMessageId)
                .filter(message ->
                        sessionId.equals(message.getSessionId()))
                .orElseThrow(() ->
                        new CustomException(ErrorCode.NOT_FOUND));

        final Instant now = clock.instant();

        final Optional<ChatContext> existingContext =
                chatContextRepository.findById(sessionId);

        if (existingContext.isPresent()) {
            final ChatContext context = existingContext.get();

            // 압축 중 다른 요청이 먼저 요약본을 갱신했는지 확인한다.
            if (!context.getLastSummarizedMessageId()
                    .equals(expectedPreviousMessageId)) {
                throw new CustomException(
                        ErrorCode.CONCURRENT_MODIFICATION
                );
            }

            context.updateSummary(
                    summary, boundaryMessage.getId(), now
            );

            return context;
        }

        if (expectedPreviousMessageId != null) {
            throw new CustomException(
                    ErrorCode.CONCURRENT_MODIFICATION
            );
        }

        return chatContextRepository.save(
                ChatContext.of(
                        sessionId,
                        summary,
                        boundaryMessage.getId(),
                        now
                )
        );
    }
}