package org.wonik.coreviaai_be.domain.assistant.sse;

/** 챗봇 SSE 이벤트별 데이터 구조. */
public final class ChatSsePayload {

    private ChatSsePayload() {
    }

    /** 요청 처리 시작 정보. */
    public record Start(
            String requestId,
            Long sessionId,
            Long userMessageId
    ) {
    }

    /** 현재 요청의 처리 진행 상태. */
    public record Progress(
            ChatProgressStage stage,
            String message
    ) {
    }

    /** 실시간으로 생성된 AI 답변 조각. */
    public record Delta(
            String text
    ) {
    }

    /** 정상 처리 종료 정보. */
    public record Done(
            String requestId,
            Long sessionId
    ) {
    }

    /** 요청 처리 실패 정보. */
    public record Error(
            String code,
            String message
    ) {
    }
}