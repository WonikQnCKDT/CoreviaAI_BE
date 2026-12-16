package org.wonik.coreviaai_be.domain.ai.assistant.lock;

import java.time.Duration;

/**
 * 동일 채팅 세션의 동시 요청을 방지하기 위한 잠금 저장소.
 * 운영에서는 Redis, 테스트에서는 메모리 구현을 사용한다.
 */
public interface ChatRequestLock {

    /** 세션의 잠금을 획득한다. 이미 처리 중인 요청이 있으면 false. */
    boolean tryAcquire(
            Long sessionId,
            String lockToken,
            Duration ttl
    );

    /** 현재 요청이 해당 세션의 잠금을 소유하고 있는지 확인한다. */
    boolean isHeldBy(
            Long sessionId,
            String lockToken
    );

    /** 자신이 획득한 잠금만 원자적으로 해제한다. */
    boolean release(
            Long sessionId,
            String lockToken
    );
}