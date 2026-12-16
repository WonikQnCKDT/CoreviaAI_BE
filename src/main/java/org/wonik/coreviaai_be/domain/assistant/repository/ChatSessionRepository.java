package org.wonik.coreviaai_be.domain.assistant.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.assistant.entity.ChatSession;

public interface ChatSessionRepository
        extends JpaRepository<ChatSession, Long> {

    Optional<ChatSession> findByIdAndUserId(
            Long id, Long userId
    );

    Optional<ChatSession> findFirstByUserIdOrderByIdDesc(
            Long userId
    );
}