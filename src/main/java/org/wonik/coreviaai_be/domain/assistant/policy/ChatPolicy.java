package org.wonik.coreviaai_be.domain.assistant.policy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 챗봇 대화 및 도구 호출에 적용할 공통 정책. */
@Component
public class ChatPolicy {

    private static final int MAX_TOOL_ROUNDS = 4;
    private static final int MAX_TOOL_CALLS = 6;
    private static final int MAX_TOOL_RESULT_BYTES = 8 * 1024;
    private static final int TOOL_TIMEOUT_SECONDS = 28;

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

    public int getMaxToolRounds() {
        return MAX_TOOL_ROUNDS;
    }

    public int getMaxToolCalls() {
        return MAX_TOOL_CALLS;
    }

    public int getMaxToolResultBytes() {
        return MAX_TOOL_RESULT_BYTES;
    }

    public int getToolTimeoutSeconds() {
        return TOOL_TIMEOUT_SECONDS;
    }
}