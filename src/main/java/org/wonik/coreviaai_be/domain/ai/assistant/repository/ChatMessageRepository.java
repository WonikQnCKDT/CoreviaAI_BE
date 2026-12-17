package org.wonik.coreviaai_be.domain.ai.assistant.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessage;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findBySessionIdOrderByIdDesc(
            Long sessionId, Pageable pageable
    );

    List<ChatMessage> findBySessionIdAndIdLessThanOrderByIdDesc(
            Long sessionId, Long cursorId, Pageable pageable
    );

    List<ChatMessage> findBySessionIdAndIdGreaterThanOrderByIdAsc(
            Long sessionId, Long messageId, Pageable pageable
    );
    List<ChatMessage> findBySessionIdAndIdGreaterThanAndIdLessThanOrderByIdAsc(
            Long sessionId,
            Long lastSummarizedMessageId,
            Long currentMessageId,
            Pageable pageable
    );
}