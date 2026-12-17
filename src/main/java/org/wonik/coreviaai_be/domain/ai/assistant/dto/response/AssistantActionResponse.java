package org.wonik.coreviaai_be.domain.ai.assistant.dto.response;

/** 승인 결과. 거절이면 noteId는 null이다. */
public record AssistantActionResponse(Long noteId) {
}
