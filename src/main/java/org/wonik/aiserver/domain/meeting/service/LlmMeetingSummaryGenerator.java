package org.wonik.aiserver.domain.meeting.service;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.aiserver.domain.meeting.api.MeetingSummaryGenerator;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResponseParser;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResultNormalizer;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResultValidator;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;

/**
 * LLM으로 회의록 초안을 만든다. 질문 만들기 → LLM 호출 → 답 읽기 → 결과 정리 → 결과 검사 순서로 진행한다.
 * LLM 호출 오류(503/504)와 답 오류(502)는 각 부품이 던지는 CustomException을 그대로 전달한다.
 * 회의 텍스트가 비어 있으면 질문을 만들 수 없어 IllegalArgumentException이 난다(업무 모듈이 먼저 걸러야 한다).
 */
@Service
public class LlmMeetingSummaryGenerator implements MeetingSummaryGenerator {

	private final MeetingPromptBuilder promptBuilder;
	private final ChatModel chatModel;
	private final MeetingSummaryResponseParser responseParser;
	private final MeetingSummaryResultNormalizer resultNormalizer;
	private final MeetingSummaryResultValidator resultValidator;

	public LlmMeetingSummaryGenerator(
		final MeetingPromptBuilder promptBuilder,
		final ChatModel chatModel,
		final MeetingSummaryResponseParser responseParser,
		final MeetingSummaryResultNormalizer resultNormalizer,
		final MeetingSummaryResultValidator resultValidator) {
		this.promptBuilder = promptBuilder;
		this.chatModel = chatModel;
		this.responseParser = responseParser;
		this.resultNormalizer = resultNormalizer;
		this.resultValidator = resultValidator;
	}

	@Override
	public AiMeetingSummaryResult summarize(final AiMeetingSummaryRequest request) {
		String systemPrompt = promptBuilder.systemPrompt();
		String userPrompt = promptBuilder.userPrompt(request);

		String answer = AiPrompt.text(chatModel.call(AiPrompt.of(AiFeature.MEETING_SUMMARY, systemPrompt, userPrompt)));

		AiMeetingSummaryResult parsed = responseParser.parse(answer);
		AiMeetingSummaryResult normalized = resultNormalizer.normalize(request, parsed);
		resultValidator.validate(request, normalized);
		return normalized;
	}
}
