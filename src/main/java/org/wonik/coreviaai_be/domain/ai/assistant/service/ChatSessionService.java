package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.ai.assistant.entity.ChatSession;
import org.wonik.coreviaai_be.domain.ai.assistant.repository.ChatSessionRepository;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 사용자별 챗봇 세션 생성 및 소유권 관리. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatSessionService {

    private final ChatSessionRepository chatSessionRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /** 기존 세션을 반환하거나 최초 세션을 생성한다. */
    @Transactional
    public ChatSession getOrCreateSession(final AuditActor actor) {
        final Long userId = requireUserId(actor);

        // 동일 사용자의 세션 생성 요청을 직렬화한다.
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() ->
                        new CustomException(ErrorCode.USER_NOT_FOUND));

        return chatSessionRepository
                .findFirstByUserIdOrderByIdDesc(userId)
                .orElseGet(() -> chatSessionRepository.save(
                        ChatSession.of(userId, clock.instant())
                ));
    }

    /** 로그인 사용자가 소유한 세션만 조회한다. */
    public ChatSession getOwnedSession(
            final AuditActor actor,
            final Long sessionId
    ) {
        final Long userId = requireUserId(actor);

        return chatSessionRepository
                .findByIdAndUserId(sessionId, userId)
                .orElseThrow(() ->
                        new CustomException(ErrorCode.NOT_FOUND));
    }

    /** 세션의 마지막 활동 시각을 갱신한다. */
    @Transactional
    public void touchSession(
            final AuditActor actor,
            final Long sessionId
    ) {
        final ChatSession session = getOwnedSession(actor, sessionId);
        session.touch(clock.instant());
    }

    private Long requireUserId(final AuditActor actor) {
        if (actor == null || actor.userId() == null) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }

        return actor.userId();
    }
}