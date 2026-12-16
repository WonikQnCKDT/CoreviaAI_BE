package org.wonik.aiserver.llm;

import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.Sleeper;

import com.openai.errors.OpenAIInvalidDataException;
import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;

/**
 * 사내 웍스 AI를 Spring AI {@link OpenAiChatModel}로 호출한다.
 * 챗봇의 스트리밍·도구 호출과 같은 구현체이고, 여기서는 동기 응답만 받는다.
 * 시간 제한(연결·응답·전체)과 재시도(일시 오류만, 지수 백오프 + 지터)는 이 클래스가 맡는다.
 * 모델은 같은 주소·키로 고른다. 기본은 초안용 모델이고, 경량 모델 목록에 있는 기능은 빠른 모델을 쓴다.
 */
@Component
@EnableConfigurationProperties({ AiLlmProperties.class, AiGovernanceProperties.class, AiFastModelProperties.class })
public class WixAiLlmClient implements LlmClient {

	private static final Logger log = LoggerFactory.getLogger(WixAiLlmClient.class);

	/** LLM 서버가 잠깐 바쁘거나 재시작 중일 때 나오는 응답이라 다시 보내 볼 가치가 있다. */
	private static final Set<Integer> RETRYABLE_STATUS = Set.of(429, 502, 503, 504);

	private final AiLlmProperties properties;
	private final Clock clock;
	private final Sleeper sleeper;
	private final RandomGenerator random;
	private final PromptGovernance governance;
	private final AiFastModelProperties fastModel;
	private final ChatModel chatModel;

	@Autowired
	public WixAiLlmClient(final AiLlmProperties properties, final AiGovernanceProperties governanceProperties,
		final AiFastModelProperties fastModel, final Clock clock) {
		this(properties, clock, Sleeper.SYSTEM, () -> ThreadLocalRandom.current().nextLong(),
			new PromptGovernance(governanceProperties), fastModel);
	}

	/** 경량 모델 지정 없이 만든다. 모든 기능이 기본 모델을 쓴다. */
	public WixAiLlmClient(final AiLlmProperties properties, final AiGovernanceProperties governanceProperties,
		final Clock clock) {
		this(properties, governanceProperties, AiFastModelProperties.none(), clock);
	}

	/** 테스트에서 가짜 쉬기·가짜 무작위를 끼우기 위한 생성자. 정책이 없으면 사내 모델만 쓴다. */
	WixAiLlmClient(final AiLlmProperties properties, final Clock clock, final Sleeper sleeper,
		final RandomGenerator random) {
		this(properties, clock, sleeper, random, new PromptGovernance(AiGovernanceProperties.internalOnly()),
			AiFastModelProperties.none());
	}

	WixAiLlmClient(final AiLlmProperties properties, final Clock clock, final Sleeper sleeper,
		final RandomGenerator random, final PromptGovernance governance, final AiFastModelProperties fastModel) {
		this.properties = properties;
		this.clock = clock;
		this.sleeper = sleeper;
		this.random = random;
		this.governance = governance;
		this.fastModel = fastModel;
		this.chatModel = openAiChatModel(properties);
	}

	@Override
	public String chat(final String systemPrompt, final String userPrompt) {
		return chat(AiFeature.WBS_DRAFT, systemPrompt, userPrompt);
	}

	@Override
	public String chat(final AiFeature feature, final String systemPrompt, final String userPrompt) {
		return complete(feature, systemPrompt, userPrompt, null);
	}

	@Override
	public String chat(
		final AiFeature feature,
		final String systemPrompt,
		final String userPrompt,
		final Map<String, Object> jsonSchema
	) {
		return complete(feature, systemPrompt, userPrompt, jsonSchema);
	}

	private String complete(
		final AiFeature feature,
		final String systemPrompt,
		final String userPrompt,
		final Map<String, Object> jsonSchema
	) {
		if (systemPrompt == null || userPrompt == null || userPrompt.isBlank()) {
			throw new IllegalArgumentException("지시문과 처리할 내용은 비어 있을 수 없다");
		}
		if (chatModel == null) {
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}

		final String model = fastModel.modelFor(feature, properties.model());
		final PreparedPrompt prepared = governance.prepare(feature, model, systemPrompt, userPrompt);
		final Instant deadline = clock.instant().plus(properties.overallDeadline());
		Throwable lastFailure = null;

		for (int attempt = 0;; attempt++) {
			final Duration remaining = Duration.between(clock.instant(), deadline);
			if (remaining.isZero() || remaining.isNegative()) {
				throw new CustomException(ErrorCode.AI_TIMEOUT, lastFailure);
			}

			try {
				// 옵션을 비우면 라이브러리 기본값(60초)이 여기서 넣은 제한 시간을 덮어쓴다.
				Duration attemptTimeout = remaining.compareTo(properties.readTimeout()) < 0
					? remaining : properties.readTimeout();
				if (attemptTimeout.toMillis() < 1) {
					attemptTimeout = Duration.ofMillis(1);
				}
				return readContent(chatModel.call(prompt(prepared, jsonSchema, attemptTimeout)), prepared.model());
			} catch (CustomException exception) {
				throw exception;
			} catch (RuntimeException exception) {
				if (isInterrupted(exception)) {
					Thread.currentThread().interrupt();
					throw new CustomException(ErrorCode.AI_NOT_READY, exception);
				}
				if (isReadTimeout(exception)) {
					throw new CustomException(ErrorCode.AI_TIMEOUT, exception);
				}
				if (isMalformed(exception)) {
					throw new CustomException(ErrorCode.AI_GENERATION_FAILED, exception);
				}
				final OpenAIServiceException serviceException = findCause(exception, OpenAIServiceException.class);
				if (serviceException != null && !RETRYABLE_STATUS.contains(serviceException.statusCode())) {
					log.warn("LLM 호출이 거절되었습니다. status={}, model={}", serviceException.statusCode(), prepared.model());
					throw new CustomException(ErrorCode.AI_NOT_READY);
				}
				if (serviceException == null && !isIoFailure(exception)) {
					throw new CustomException(ErrorCode.AI_NOT_READY, exception);
				}
				final String failureReason = serviceException != null
					? "status " + serviceException.statusCode()
					: exception.getClass().getSimpleName();
				lastFailure = exception;
				if (attempt >= properties.maxRetries()) {
					throw new CustomException(ErrorCode.AI_NOT_READY, lastFailure);
				}
				final Duration delay = backoffDelay(attempt);
				if (delay.compareTo(Duration.between(clock.instant(), deadline)) >= 0) {
					throw new CustomException(ErrorCode.AI_TIMEOUT, lastFailure);
				}
				log.warn("LLM 호출 실패, 재시도합니다. attempt={}/{}, reason={}",
					attempt + 1, properties.maxRetries() + 1, failureReason);
				sleep(delay);
			}
		}
	}

	private static ChatModel openAiChatModel(final AiLlmProperties properties) {
		if (!properties.isConfigured() || !isHttpUrl(properties.baseUrl())) {
			return null;
		}
		final String apiKey = properties.apiKey() == null ? "" : properties.apiKey();
		final OpenAiChatOptions options = OpenAiChatOptions.builder()
			.baseUrl(normalizeBaseUrl(properties.baseUrl()))
			.apiKey(apiKey)
			.model(properties.model())
			.timeout(properties.readTimeout())
			.maxRetries(0)
			.build();
		return OpenAiChatModel.builder().options(options).build();
	}

	private static Prompt prompt(final PreparedPrompt prepared, final Map<String, Object> jsonSchema,
		final Duration timeout) {
		final OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
			.model(prepared.model())
			.timeout(timeout);
		if (jsonSchema != null) {
			final Map<String, Object> schemaBody = new LinkedHashMap<>();
			schemaBody.put("name", "task_elaboration");
			schemaBody.put("schema", jsonSchema);
			final Map<String, Object> responseFormat = new LinkedHashMap<>();
			responseFormat.put("type", "json_schema");
			responseFormat.put("json_schema", schemaBody);
			final Map<String, Object> extraBody = new LinkedHashMap<>();
			extraBody.put("format", jsonSchema);
			extraBody.put("response_format", responseFormat);
			options.extraBody(extraBody);
		}
		return new Prompt(List.of(
			new SystemMessage(prepared.systemPrompt()),
			new UserMessage(prepared.userPrompt())), options.build());
	}

	private static String readContent(final ChatResponse response, final String model) {
		if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		final String text = response.getResult().getOutput().getText();
		if (text == null || text.isBlank()) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
			log.info("LLM 사용량: model={}, promptTokens={}, completionTokens={}, totalTokens={}",
				model,
				response.getMetadata().getUsage().getPromptTokens(),
				response.getMetadata().getUsage().getCompletionTokens(),
				response.getMetadata().getUsage().getTotalTokens());
		}
		return text;
	}

	private static boolean isHttpUrl(final String baseUrl) {
		try {
			final URI uri = URI.create(normalizeBaseUrl(baseUrl));
			final String scheme = uri.getScheme();
			return uri.getHost() != null
				&& ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static String normalizeBaseUrl(final String baseUrl) {
		String normalized = baseUrl.trim();
		while (normalized.endsWith("/")) {
			normalized = normalized.substring(0, normalized.length() - 1);
		}
		return normalized;
	}

	private static boolean isInterrupted(final Throwable exception) {
		for (Throwable current = exception; current != null; current = current.getCause()) {
			if (current instanceof InterruptedException) {
				return true;
			}
		}
		return false;
	}

	private static boolean isReadTimeout(final Throwable exception) {
		for (Throwable current = exception; current != null; current = current.getCause()) {
			if (current instanceof HttpTimeoutException) {
				return true;
			}
			if (current instanceof InterruptedIOException) {
				final String message = current.getMessage();
				return message == null || !message.toLowerCase(Locale.ROOT).contains("connect");
			}
		}
		return false;
	}

	private static boolean isMalformed(final Throwable exception) {
		return findCause(exception, OpenAIInvalidDataException.class) != null;
	}

	private static boolean isIoFailure(final Throwable exception) {
		return findCause(exception, OpenAIIoException.class) != null
			|| findCause(exception, ConnectException.class) != null
			|| findCause(exception, HttpConnectTimeoutException.class) != null;
	}

	private static <T extends Throwable> T findCause(final Throwable exception, final Class<T> type) {
		for (Throwable current = exception; current != null; current = current.getCause()) {
			if (type.isInstance(current)) {
				return type.cast(current);
			}
		}
		return null;
	}

	/**
	 * 지수 백오프 + 지터. 상한을 0.5 → 1 → 2초…로 늘리고(최대 retryMaxDelay), 그 절반~전체 사이에서 무작위로 고른다.
	 * 여러 요청이 동시에 실패해도 같은 순간에 한꺼번에 재시도하지 않게 하기 위함이다.
	 */
	private Duration backoffDelay(final int attempt) {
		final long capMillis = Math.min(properties.retryMaxDelay().toMillis(),
			properties.retryInitialDelay().toMillis() * (1L << Math.min(attempt, 20)));
		final long halfMillis = capMillis / 2;
		return Duration.ofMillis(halfMillis + (long) (random.nextDouble() * (capMillis - halfMillis)));
	}

	private void sleep(final Duration delay) {
		try {
			sleeper.sleep(delay);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new CustomException(ErrorCode.AI_NOT_READY, exception);
		}
	}
}
