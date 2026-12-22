package org.wonik.coreviaai_be.domain.ai.assistant.sse;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentOutcome;
import org.wonik.global.common.exception.ErrorCode;

import lombok.extern.slf4j.Slf4j;

/** 챗봇 질문 한 건의 SSE 연결 및 이벤트 전송을 관리한다. */
@Slf4j
public class ChatSseStream {

    private final SseEmitter emitter;
    private final String requestId = UUID.randomUUID().toString();
    private final long startedNanos = System.nanoTime();

    private final AtomicBoolean connected =
            new AtomicBoolean(true);

    public ChatSseStream(final long timeoutMillis) {

        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException(
                    "Invalid SSE timeout"
            );
        }

        this.emitter = new SseEmitter(timeoutMillis);
        log.debug("assistant.stream requestId={} event=started", requestId);

        emitter.onCompletion(() -> disconnect("closed"));

        emitter.onTimeout(() -> {
            disconnect("timeout");
            emitter.complete();
        });

        emitter.onError(error -> disconnect("disconnected"));
    }

    private void disconnect(final String event) {
        if (connected.getAndSet(false)) {
            log.debug("assistant.stream requestId={} event={} elapsedMs={}", requestId, event, elapsedMillis());
        }
    }

    private long elapsedMillis() {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }

    public void sendStart(final Long sessionId, final Long userMessageId) {
        send(ChatSseEventType.START, new ChatSsePayload.Start(requestId, sessionId, userMessageId));
    }

    public void sendProgress(final ChatProgressStage stage) {
        if (send(ChatSseEventType.PROGRESS, new ChatSsePayload.Progress(stage, stage.getMessage()))
                && stage == ChatProgressStage.GENERATING) {
            log.debug("assistant.stream requestId={} event=first_model_text elapsedMs={}", requestId, elapsedMillis());
        }
    }

    public void sendDone(final Long sessionId, final AgentOutcome outcome, final boolean aiGenerated) {
        if (send(ChatSseEventType.DONE, new ChatSsePayload.Done(requestId, sessionId))) {
            log.debug("assistant.stream requestId={} event=done outcome={} aiGenerated={} elapsedMs={}",
                    requestId, outcome, aiGenerated, elapsedMillis());
        }
    }

    public void sendError(final ErrorCode code) {
        log.debug("assistant.stream requestId={} event=error code={} elapsedMs={}", requestId, code.name(), elapsedMillis());
        send(ChatSseEventType.ERROR, new ChatSsePayload.Error(code.name(), code.getMessage()));
    }

    /** Controller에서 반환할 SSE 연결 객체. */
    public SseEmitter getEmitter() {
        return emitter;
    }

    /** 추가 이벤트 전송이 가능한 상태인지 확인한다. */
    public boolean isConnected() {
        return connected.get();
    }

    /** SSE 이벤트와 데이터를 전송한다. */
    public synchronized boolean send(
            final ChatSseEventType eventType,
            final Object payload
    ) {
        if (!connected.get()) {
            return false;
        }

        try {
            emitter.send(
                    SseEmitter.event()
                            .name(eventType.getEventName())
                            .data(payload, MediaType.APPLICATION_JSON)
            );

            return true;

        } catch (final IOException | IllegalStateException exception) {

            disconnect("send_failed");

            return false;
        }
    }

    /** SSE 연결을 정상 종료한다. */
    public synchronized void complete() {

        if (connected.getAndSet(false)) {
            emitter.complete();
        }
    }
}
