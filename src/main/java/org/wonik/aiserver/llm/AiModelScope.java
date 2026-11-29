package org.wonik.aiserver.llm;

/** 전송 대상. INTERNAL은 사내 모델, EXTERNAL은 멀티모델 서비스의 외부 모델이다. */
public enum AiModelScope {
	INTERNAL,
	EXTERNAL
}
