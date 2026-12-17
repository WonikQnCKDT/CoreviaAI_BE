package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessage;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessageRole;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatSession;
import org.wonik.coreviaai_be.domain.ai.assistant.repository.ChatMessageRepository;
import org.wonik.global.audit.AuditActor;

import lombok.RequiredArgsConstructor;

/** 챗봇 메시지 원본 저장 및 대화 이력 조회. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatMessageService {

    private final ChatMessageRepository chatMessageRepository;
    private final ChatSessionService chatSessionService;
    private final Clock clock;

    /** 사용자 질문을 저장한다. */
    @Transactional
    public ChatMessage saveUserMessage(
            final AuditActor actor,
            final Long sessionId,
            final String content
    ) {
        return saveMessage(
                actor, sessionId, ChatMessageRole.USER, content
        );
    }

    /** 생성이 완료된 AI 답변을 저장한다. */
    @Transactional
    public ChatMessage saveAssistantMessage(
            final AuditActor actor,
            final Long sessionId,
            final String content
    ) {
        return saveMessage(
                actor, sessionId, ChatMessageRole.ASSISTANT, content
        );
    }

    /** 최근 대화 또는 이전 대화 이력을 조회한다. */
    public List<ChatMessage> getMessages(
            final AuditActor actor,
            final Long sessionId,
            final Long cursorId,
            final int size
    ) {
        chatSessionService.getOwnedSession(actor, sessionId);

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Invalid page size");
        }

        final PageRequest pageable = PageRequest.of(0, size);

        if (cursorId == null) {
            return chatMessageRepository
                    .findBySessionIdOrderByIdDesc(
                            sessionId, pageable
                    );
        }

        return chatMessageRepository
                .findBySessionIdAndIdLessThanOrderByIdDesc(
                        sessionId, cursorId, pageable
                );
    }

    /** 세션 소유권을 확인한 후 메시지를 저장한다. */
    private ChatMessage saveMessage(
            final AuditActor actor,
            final Long sessionId,
            final ChatMessageRole role,
            final String content
    ) {
        final ChatSession session =
                chatSessionService.getOwnedSession(actor, sessionId);

        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Empty chat message");
        }

        final Instant now = clock.instant();

        final ChatMessage message = chatMessageRepository.save(
                ChatMessage.of(sessionId, role, content, now)
        );

        session.touch(now);

        return message;
    }
}