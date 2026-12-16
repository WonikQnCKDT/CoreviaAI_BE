package org.wonik.coreviaai_be.domain.ai.assistant.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 세션별 누적 대화 요약 및 압축 경계 관리. */
@Getter
@Entity
@Table(name = "chat_contexts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatContext {

    @Id
    @Column(name = "session_id", updatable = false)
    private Long sessionId;

    @Column(name = "context_summary", nullable = false)
    private String contextSummary;

    @Column(name = "last_summarized_message_id", nullable = false)
    private Long lastSummarizedMessageId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private ChatContext(
            final Long sessionId,
            final String contextSummary,
            final Long lastSummarizedMessageId,
            final Instant now
    ) {
        this.sessionId = sessionId;
        this.contextSummary = contextSummary;
        this.lastSummarizedMessageId = lastSummarizedMessageId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static ChatContext of(
            final Long sessionId,
            final String contextSummary,
            final Long lastSummarizedMessageId,
            final Instant now
    ) {
        return new ChatContext(
                sessionId, contextSummary, lastSummarizedMessageId, now
        );
    }

    public void updateSummary(
            final String contextSummary,
            final Long lastSummarizedMessageId,
            final Instant now
    ) {
        if (lastSummarizedMessageId <= this.lastSummarizedMessageId) {
            throw new IllegalArgumentException("Invalid summary boundary");
        }

        this.contextSummary = contextSummary;
        this.lastSummarizedMessageId = lastSummarizedMessageId;
        this.updatedAt = now;
    }
}