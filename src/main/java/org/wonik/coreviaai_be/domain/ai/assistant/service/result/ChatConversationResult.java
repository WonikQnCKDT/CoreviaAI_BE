package org.wonik.coreviaai_be.domain.ai.assistant.service.result;

import java.util.List;

import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatMessageRole;

/** AI Agent에 전달하기 위해 구성한 챗봇 대화 정보. */
public record ChatConversationResult(
        String contextSummary,
        List<DialogueMessage> recentMessages,
        String question
) {

    public ChatConversationResult {
        recentMessages = List.copyOf(recentMessages);
    }

    /** 이전 대화 원문의 발화 주체와 내용. */
    public record DialogueMessage(
            ChatMessageRole role,
            String content
    ) {
    }
}
