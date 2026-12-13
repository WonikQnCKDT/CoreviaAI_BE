package org.wonik.aiserver.domain.chat.service;

import java.util.List;

import org.springframework.stereotype.Component;

/** 챗봇의 대화 컨텍스트와 현재 질문을 조합한다. */
@Component
public class ChatPromptBuilder {

    public String build(
            final String contextSummary,
            final List<DialogueMessage> recentMessages,
            final String currentQuestion
    ) {
        if (currentQuestion == null || currentQuestion.isBlank()) {
            throw new IllegalArgumentException("Empty question");
        }

        final StringBuilder prompt = new StringBuilder();

        prompt.append("[이전 대화 요약]\n");

        if (contextSummary == null || contextSummary.isBlank()) {
            prompt.append("이전 대화 요약 없음\n");
        } else {
            prompt.append(contextSummary).append("\n");
        }

        prompt.append("\n[최근 대화 원문]\n");

        for (final DialogueMessage message : recentMessages) {
            prompt.append(message.role())
                    .append(": ")
                    .append(message.content())
                    .append("\n");
        }

        prompt.append("\n[현재 사용자 질문]\n");
        prompt.append(currentQuestion);

        return prompt.toString();
    }

    public record DialogueMessage(
            String role,
            String content
    ) {
    }
}