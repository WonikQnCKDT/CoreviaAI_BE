package org.wonik.aiserver.domain.kb.service;

import org.springframework.stereotype.Service;
import org.wonik.aiserver.domain.kb.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.kb.api.AiKbAnswerResult;
import org.wonik.aiserver.domain.kb.api.KbAnswerGenerator;
import org.wonik.aiserver.domain.kb.policy.KbAnswerResponseParser;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.LlmClient;

/**
 * LLM으로 지식 허브 질문의 답을 만든다(FR-KB-03). 질문 만들기 → LLM 호출 → 답 읽기·검사 순서로 진행한다.
 * LLM 호출 오류(503/504)와 답 오류(502)는 각 부품이 던지는 CustomException을 그대로 전달한다.
 * 질문이나 문서가 비어 있으면 질문을 만들 수 없어 IllegalArgumentException이 난다(업무 모듈이 먼저 걸러야 한다).
 */
@Service
public class LlmKbAnswerGenerator implements KbAnswerGenerator {

	private final KbPromptBuilder promptBuilder;
	private final LlmClient llmClient;
	private final KbAnswerResponseParser responseParser;

	public LlmKbAnswerGenerator(
		final KbPromptBuilder promptBuilder,
		final LlmClient llmClient,
		final KbAnswerResponseParser responseParser) {
		this.promptBuilder = promptBuilder;
		this.llmClient = llmClient;
		this.responseParser = responseParser;
	}

	@Override
	public AiKbAnswerResult answer(final AiKbAnswerRequest request) {
		final String systemPrompt = promptBuilder.systemPrompt();
		final String userPrompt = promptBuilder.userPrompt(request);

		final String llmText = llmClient.chat(AiFeature.KB_ANSWER, systemPrompt, userPrompt);

		return responseParser.parse(request, llmText);
	}
}