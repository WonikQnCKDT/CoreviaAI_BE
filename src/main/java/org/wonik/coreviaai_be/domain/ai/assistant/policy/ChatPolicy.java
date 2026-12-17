package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 챗봇의 대화 유지 및 컨텍스트 압축 정책. */
@Component
public class ChatPolicy {

    private final int recentTurns;
    private final int contextTokenBudget;

    public ChatPolicy(
            @Value("${app.ai.chat.recent-turns:5}")
            final int recentTurns,

            @Value("${app.ai.chat.context-token-budget:6000}")
            final int contextTokenBudget
    ) {
        if (recentTurns < 1 || recentTurns > 20) {
            throw new IllegalArgumentException(
                    "Invalid recent turns"
            );
        }

        if (contextTokenBudget <= 0) {
            throw new IllegalArgumentException(
                    "Invalid context token budget"
            );
        }

        this.recentTurns = recentTurns;
        this.contextTokenBudget = contextTokenBudget;
    }

    public int getRecentTurns() {
        return recentTurns;
    }

    public int getRecentMessageLimit() {
        return recentTurns * 2;
    }

    public int getContextTokenBudget() {
        return contextTokenBudget;
    }

    public boolean shouldCompress(final int estimatedTokens) {
        return estimatedTokens > contextTokenBudget;
    }
}