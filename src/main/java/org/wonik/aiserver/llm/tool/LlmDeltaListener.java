package org.wonik.aiserver.llm.tool;

/** 스트리밍 답변 조각. 예외가 나도 호출한 쪽 생성을 멈추지 않게 구현한다. */
public interface LlmDeltaListener {

	LlmDeltaListener NONE = text -> {
	};

	void onText(String text);
}
