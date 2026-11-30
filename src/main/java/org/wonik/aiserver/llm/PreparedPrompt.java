package org.wonik.aiserver.llm;

/** 전송 직전에 모델과 가려진 지시문이 정해진 상태. 원문은 담지 않는다. */
public record PreparedPrompt(String model, AiModelScope scope, String systemPrompt, String userPrompt) {
}
