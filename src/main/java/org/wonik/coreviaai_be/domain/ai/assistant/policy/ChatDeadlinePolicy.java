package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 챗봇 전체 요청의 제한 시간 및 마감 시각 관리. */
@Component
public class ChatDeadlinePolicy {

    private final Clock clock;
    private final Duration requestTimeout;

    public ChatDeadlinePolicy(
            final Clock clock,

            @Value("${app.ai.chat.request-timeout-seconds:30}")
            final int requestTimeoutSeconds
    ) {
        if (requestTimeoutSeconds <= 0) {
            throw new IllegalArgumentException(
                    "Invalid chat request timeout"
            );
        }

        this.clock = clock;
        this.requestTimeout =
                Duration.ofSeconds(requestTimeoutSeconds);
    }

    /** 최초 요청 접수 시 전체 마감 시각을 생성한다. */
    public Instant createDeadline() {
        return clock.instant().plus(requestTimeout);
    }

    /** 현재 남은 처리 가능 시간을 반환한다. */
    public Duration remaining(final Instant deadline) {
        final Duration remaining =
                Duration.between(clock.instant(), deadline);

        if (remaining.isZero() || remaining.isNegative()) {
            throw new CustomException(ErrorCode.AI_TIMEOUT);
        }

        return remaining;
    }

    /** 전체 마감 시각을 초과했는지 확인한다. */
    public void checkDeadline(final Instant deadline) {
        remaining(deadline);
    }

    /** 전체 요청 제한 시간을 반환한다. */
    public Duration getRequestTimeout() {
        return requestTimeout;
    }
}