package org.wonik.aiserver.domain.chat.api;

/** 모델이 만든 답과 의도. 출처·승인 제안은 업무 모듈이 도구 실행 결과로 따로 모은다. */
public record AiChatAnswer(String text, IntentDecision intent) {

	public AiChatAnswer {
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("text는 비어 있을 수 없다");
		}
		if (intent == null) {
			throw new IllegalArgumentException("intent는 비어 있을 수 없다");
		}
	}
}
