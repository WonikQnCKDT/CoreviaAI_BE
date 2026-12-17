package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.ChatDeadlinePolicy;
import org.wonik.coreviaai_be.domain.ai.assistant.sse.ChatSseEventType;
import org.wonik.coreviaai_be.domain.ai.assistant.sse.ChatSsePayload;
import org.wonik.coreviaai_be.domain.ai.assistant.sse.ChatSseStream;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.extern.slf4j.Slf4j;

/** 챗봇 비동기 작업 실행 및 SSE 오류 처리를 관리한다. */
@Service
@Slf4j
public class ChatRequestExecutor {

    private final ExecutorService chatExecutor;
    private final ChatDeadlinePolicy chatDeadlinePolicy;

    public ChatRequestExecutor(
            @Qualifier("chatExecutor")
            final ExecutorService chatExecutor,
            final ChatDeadlinePolicy chatDeadlinePolicy
    ) {
        this.chatExecutor = chatExecutor;
        this.chatDeadlinePolicy = chatDeadlinePolicy;
    }

    /** 챗봇 처리 작업을 전용 실행기에 전달한다. */
    public boolean submit(
            final ChatSseStream stream,
            final Instant deadline,
            final Runnable task
    ) {
        try {
            chatExecutor.execute(() -> {
                try {
                    // 대기열에서 기다린 시간도 제한에 포함한다.
                    checkDeadline(deadline);

                    // 실제 챗봇 처리 작업 실행
                    task.run();

                } catch (final CustomException exception) {
                    sendError(
                            stream,
                            exception.getErrorCode()
                    );

                } catch (final RuntimeException exception) {
                    log.warn(
                            "챗봇 요청 처리 실패. exceptionType={}",
                            exception.getClass().getSimpleName()
                    );

                    sendError(
                            stream,
                            ErrorCode.INTERNAL_SERVER_ERROR
                    );

                } finally {
                    // 정상 완료 및 오류 발생 후 연결 정리
                    stream.complete();
                }
            });

            return true;

        } catch (final RejectedExecutionException exception) {
            // 작업 스레드와 대기열이 모두 사용 중인 경우
            sendError(
                    stream,
                    ErrorCode.AI_NOT_READY
            );

            stream.complete();

            return false;
        }
    }

    /** 요청의 절대 마감 시각을 초과했는지 확인한다. */
    public void checkDeadline(final Instant deadline) {
        chatDeadlinePolicy.checkDeadline(deadline);
    }

    /** 공통 오류 코드를 SSE 오류 이벤트로 전달한다. */
    private void sendError(
            final ChatSseStream stream,
            final ErrorCode errorCode
    ) {
        stream.send(
                ChatSseEventType.ERROR,
                new ChatSsePayload.Error(
                        errorCode.name(),
                        errorCode.getMessage()
                )
        );
    }
}