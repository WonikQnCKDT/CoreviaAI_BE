package org.wonik.coreviaai_be.domain.ai.assistant.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatContext;

public interface ChatContextRepository
        extends JpaRepository<ChatContext, Long> {
}