package org.wonik.coreviaai_be.domain.ai.assistant.action;

import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;

/**
 * 사용자 확인 전에 Redis에 보관하는 저장 제안. 본문은 로그에 남기지 않는다.
 */
public record PendingAction(
	String actionId,
	Long userId,
	Long sessionId,
	AgentPendingAction proposal
) {

	public PendingAction {
		if (actionId == null || actionId.isBlank()) {
			throw new IllegalArgumentException("actionId는 비어 있을 수 없다");
		}
		if (userId == null || userId <= 0) {
			throw new IllegalArgumentException("userId는 0보다 커야 한다");
		}
		if (proposal == null) {
			throw new IllegalArgumentException("proposal은 비어 있을 수 없다");
		}
	}

	@Override
	public String toString() {
		return "PendingAction[actionId=" + actionId + ", userId=" + userId + ", type=" + proposal.type() + "]";
	}
}
