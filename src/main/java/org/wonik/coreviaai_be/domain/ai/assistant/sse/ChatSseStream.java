package org.wonik.coreviaai_be.domain.ai.assistant.sse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import lombok.extern.slf4j.Slf4j;

/** 챗봇 질문 한 건의 SSE 연결 및 이벤트 전송을 관리한다. */
@Slf4j
public class ChatSseStream {

    private final SseEmitter emitter;

    private final AtomicBoolean connected =
            new AtomicBoolean(true);

    public ChatSseStream(final long timeoutMillis) {

        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException(
                    "Invalid SSE timeout"
            );
        }

        this.emitter = new SseEmitter(timeoutMillis);

        emitter.onCompletion(() -> connected.set(false));

        emitter.onTimeout(() -> {
            connected.set(false);
            emitter.complete();
        });

        emitter.onError(error -> connected.set(false));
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

            connected.set(false);

            log.debug(
                    "챗봇 SSE 이벤트 전송 실패. eventType={}",
                    eventType
            );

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
