package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * 질문이 "현재 노트 요약" 요청인지 판단한다(규칙 기반, LLM 미사용).
 * 요약 요청이 아니면 지식 허브 질문 응답으로 보낸다. 판단 기준은 "요약"이라는 낱말 하나로 좁게 둔다.
 */
@Component
public class AssistantRouter {

	private static final String SUMMARY_WORD = "요약";

	public boolean isSummaryRequest(final String question) {
		if (question == null || question.isBlank()) {
			return false;
		}
		return question.toLowerCase(Locale.ROOT).contains(SUMMARY_WORD);
	}
}
