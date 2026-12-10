package org.wonik.aiserver.domain.task;

import java.util.List;

/** LLM이 돌려준 업무 구체화 초안. 모델이 쓴 문장을 그대로 담는다. */
public record TaskElaborationContent(
	String goal,
	String deliverable,
	String completionConditions,
	List<String> questions
) {
}
