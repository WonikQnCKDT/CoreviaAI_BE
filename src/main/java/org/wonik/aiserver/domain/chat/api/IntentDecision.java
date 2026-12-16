package org.wonik.aiserver.domain.chat.api;

/** 이번 답변에서 고른 의도. toolName은 마지막으로 쓴 도구이며 도구를 쓰지 않았으면 null이다. */
public record IntentDecision(AssistantIntent intent, String toolName) {

	public IntentDecision {
		if (intent == null) {
			throw new IllegalArgumentException("intent는 비어 있을 수 없다");
		}
	}
}
