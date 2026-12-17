package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import java.util.List;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.chat.policy.ChatTokenEstimator;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessage;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessageRole;

import lombok.RequiredArgsConstructor;

/** 컨텍스트 압축 대상과 원문 유지 대화를 구분한다. */
@Component
@RequiredArgsConstructor
public class ChatContextSelector {

    private final ChatPolicy chatPolicy;
    private final ChatTokenEstimator tokenEstimator;

    public Selection select(
            final String existingSummary,
            final List<ChatMessage> messages,
            final String currentQuestion
    ) {
        long estimatedTokens =
                tokenEstimator.estimateText(existingSummary);

        estimatedTokens +=
                tokenEstimator.estimateMessage(currentQuestion);

        for (final ChatMessage message : messages) {
            estimatedTokens +=
                    tokenEstimator.estimateMessage(message.getContent());
        }

        // 토큰 예산을 초과하지 않으면 압축하지 않는다.
        if (estimatedTokens <= chatPolicy.getContextTokenBudget()) {
            return new Selection(
                    List.of(),
                    List.copyOf(messages),
                    estimatedTokens,
                    false
            );
        }

        // 최신 사용자 질문부터 역순으로 최근 턴의 시작점을 찾는다.
        int questionCount = 0;
        int splitIndex = 0;

        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).getRole() == ChatMessageRole.USER) {
                questionCount++;

                if (questionCount == chatPolicy.getRecentTurns()) {
                    splitIndex = i;
                    break;
                }
            }
        }

        // 오래된 대화가 없다면 압축 가능한 대상이 없는 상태다.
        if (splitIndex == 0) {
            return new Selection(
                    List.of(),
                    List.copyOf(messages),
                    estimatedTokens,
                    true
            );
        }

        return new Selection(
                List.copyOf(messages.subList(0, splitIndex)),
                List.copyOf(messages.subList(splitIndex, messages.size())),
                estimatedTokens,
                false
        );
    }

    public record Selection(
            List<ChatMessage> messagesToCompress,
            List<ChatMessage> recentMessages,
            long estimatedTokens,
            boolean requiresBudgetReduction
    ) {
        public boolean needsCompression() {
            return !messagesToCompress.isEmpty();
        }
    }
}