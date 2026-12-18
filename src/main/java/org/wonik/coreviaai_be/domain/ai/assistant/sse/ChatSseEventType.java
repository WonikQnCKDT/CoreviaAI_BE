package org.wonik.coreviaai_be.domain.ai.assistant.sse;

/** 챗봇 SSE 응답 이벤트 종류. */
public enum ChatSseEventType {

    START("start"),
    PROGRESS("progress"),
    DELTA("delta"),
    RESULT("result"),
    DONE("done"),
    ERROR("error");

    private final String eventName;

    ChatSseEventType(final String eventName) {
        this.eventName = eventName;
    }

    public String getEventName() {
        return eventName;
    }
}