package org.wonik.coreviaai_be.domain.ai.assistant.action;

import java.time.Duration;
import java.util.Optional;

/** 승인 대기 제안 저장소. 소비는 소유자가 한 번만 할 수 있다. */
public interface PendingActionStore {

	void save(PendingAction action, Duration ttl);

	Optional<PendingAction> find(String actionId);

	/** 저장값의 사용자와 같으면 지우고 true. 없거나 다른 사용자면 false. */
	boolean consume(String actionId, Long userId);
}
