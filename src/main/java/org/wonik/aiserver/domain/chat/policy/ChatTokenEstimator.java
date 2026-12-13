package org.wonik.aiserver.domain.chat.policy;

import java.nio.charset.StandardCharsets;

import org.springframework.stereotype.Component;

/** 챗봇 입력의 토큰 사용량을 보수적으로 추정한다. */
@Component
public class ChatTokenEstimator {

    private static final int MESSAGE_OVERHEAD = 8;

    /** 모델별 정확한 토큰 수가 아닌 입력 크기 추정값이다. */
    public int estimateText(final String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }

        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    /** 역할 및 메시지 형식에 대한 여유분을 함께 계산한다. */
    public int estimateMessage(final String content) {
        return Math.addExact(
                estimateText(content),
                MESSAGE_OVERHEAD
        );
    }
}