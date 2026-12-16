package org.wonik.aiserver.domain.worklog.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryGenerator;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.policy.WorklogSummaryResponseParser;
import org.wonik.aiserver.domain.worklog.policy.WorklogSummaryResultValidator;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

@Service
public class LlmWorklogSummaryGenerator implements WorklogSummaryGenerator {

	private final WorklogSummaryPromptBuilder promptBuilder;
	private final ChatModel chatModel;
	private final WorklogSummaryResponseParser responseParser;
	private final WorklogSummaryResultValidator resultValidator;
	private final Clock clock;
	private final boolean enabled;

	public LlmWorklogSummaryGenerator(final WorklogSummaryPromptBuilder promptBuilder, final ChatModel chatModel,
		final WorklogSummaryResponseParser responseParser, final WorklogSummaryResultValidator resultValidator,
		final Clock clock, @Value("${app.ai.worklog-summary.enabled:false}") final boolean enabled) {
		this.promptBuilder = promptBuilder;
		this.chatModel = chatModel;
		this.responseParser = responseParser;
		this.resultValidator = resultValidator;
		this.clock = clock;
		this.enabled = enabled;
	}

	@Override
	public WorklogSummaryResult generate(final WorklogSummaryRequest request, final Duration remaining) {
		if (!enabled) {
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}
		if (remaining == null) {
			throw new IllegalArgumentException("The worklog summary time budget is required");
		}
		final Instant started = clock.instant();
		requireTime(started, remaining);

		final String systemPrompt = promptBuilder.systemPrompt();
		final String userPrompt = promptBuilder.userPrompt(request);
		requireTime(started, remaining);

		// An in-flight synchronous call follows the shared client's own deadline.
		final String answer = AiPrompt.text(chatModel.call(AiPrompt.of(AiFeature.WORKLOG_SUMMARY, systemPrompt, userPrompt)));
		requireTime(started, remaining);

		final WorklogSummaryResult result = responseParser.parse(answer);
		resultValidator.validate(request, result);
		requireTime(started, remaining);
		return result;
	}

	private void requireTime(final Instant started, final Duration remaining) {
		if (remaining.isZero() || remaining.isNegative()
			|| Duration.between(started, clock.instant()).compareTo(remaining) >= 0) {
			throw new CustomException(ErrorCode.AI_TIMEOUT);
		}
	}
}
