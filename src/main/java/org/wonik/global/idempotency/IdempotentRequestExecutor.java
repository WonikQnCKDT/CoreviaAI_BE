package org.wonik.global.idempotency;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.entity.User;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 생성 요청의 request_id 멱등 처리. 같은 사용자·범위·request_id의 첫 요청 응답을 보관하고 재전송에는 그대로 돌려준다.
 * <ul>
 * <li>같은 request_id와 같은 요청 해시: 저장된 응답을 돌려주고 동작은 다시 실행하지 않는다.</li>
 * <li>같은 request_id와 다른 요청 해시: 409 REQUEST_ID_CONFLICT.</li>
 * <li>동작이 실패하면 아무것도 저장하지 않으므로 같은 request_id로 다시 보낼 수 있다.</li>
 * <li>재생 전에 호출자가 넘긴 권한 확인({@code replayGuard})을 먼저 실행한다. 권한이 회수됐거나 프로젝트에 접근할 수 없으면
 * 저장된 응답을 돌려주지 않고 그 예외가 그대로 나간다. 같은 사용자의 요청이어도 409보다 먼저 확인한다.</li>
 * </ul>
 * 사용자 행을 먼저 잠가 같은 사용자의 동시 재전송을 직렬화한다. 호출자의 트랜잭션 안에서만 동작한다.
 */
@Component
@RequiredArgsConstructor
public class IdempotentRequestExecutor {

	/** 응답 보관 기간. 팀 확인 대기 제안값이다. */
	static final Duration RETENTION = Duration.ofHours(24);

	private final IdempotencyRecordRepository repository;
	private final EntityManager entityManager;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	/** 권한이 요청자 본인 소유 자원뿐이라 별도 확인이 필요 없거나, 호출자가 매 요청 앞서 이미 확인하는 경우에만 쓴다. */
	public static final Runnable NO_REPLAY_GUARD = () -> {
	};

	/**
	 * @param replayGuard 저장된 응답을 재생하기 직전에 실행하는 권한 확인. {@code action}이 하는 접근·권한 검사와 같은 규칙이어야 하고,
	 *                    상태 검사(중복·전이 가능 여부)는 넣지 않는다
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public <T> T execute(final Long userId, final String requestScope, final UUID requestId,
		final String requestHash, final Class<T> resultType, final Runnable replayGuard, final Supplier<T> action) {
		lockUser(userId);
		final Instant now = clock.instant();
		final String requestIdText = requestId.toString();
		final IdempotencyRecord existing = repository
			.findByUserIdAndRequestScopeAndRequestId(userId, requestScope, requestIdText)
			.orElse(null);
		if (existing != null) {
			if (!existing.isExpiredAt(now)) {
				replayGuard.run();
				if (!existing.getRequestHash().equals(requestHash)) {
					throw new CustomException(ErrorCode.REQUEST_ID_CONFLICT);
				}
				return objectMapper.readValue(existing.getResponseBody(), resultType);
			}
			// 보관 기간이 지난 기록은 지우고 새 요청으로 다시 처리한다.
			repository.delete(existing);
			repository.flush();
		}
		final T result = action.get();
		repository.saveAndFlush(IdempotencyRecord.create(userId, requestScope, requestIdText, requestHash,
			objectMapper.writeValueAsString(result), now, now.plus(RETENTION)));
		return result;
	}

	/** 같은 사용자의 생성 요청을 직렬화한다. 잠금 대기 실패는 내부 원인을 숨기고 동시 변경 오류로 바꾼다. */
	private void lockUser(final Long userId) {
		try {
			if (entityManager.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE) == null) {
				throw new CustomException(ErrorCode.USER_NOT_FOUND);
			}
		} catch (final LockTimeoutException | PessimisticLockException ex) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION, ex);
		}
	}
}
