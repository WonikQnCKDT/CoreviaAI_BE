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
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.Sleeper;

import com.openai.errors.OpenAIInvalidDataException;
import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;

import reactor.core.publisher.Flux;

/**
 * Spring이 만든 {@link OpenAiChatModel} 하나로 웍스 AI를 호출한다.
 * 동기 {@code call()}은 가드레일, 재시도, 마감 시간, JSON 스키마를 적용한다.
 * 도구가 있는 챗봇은 {@link #streamWithTools}가 도구 반복을 한 번만 돌리고,
 * {@code stream()}은 그 반복의 한 회차만 모델에 넘긴다.
 */
@Component
@Primary
@EnableConfigurationProperties({ AiLlmProperties.class, AiGovernanceProperties.class, AiFastModelProperties.class })
public class GovernedChatModel implements ChatModel {

	private static final Logger log = LoggerFactory.getLogger(GovernedChatModel.class);

	/** LLM 서버가 잠깐 바쁘거나 재시작 중일 때 나오는 응답이라 다시 보내 볼 가치가 있다. */
	private static final Set<Integer> RETRYABLE_STATUS = Set.of(429, 502, 503, 504);

	private final ChatModel delegate;
	private final AiLlmProperties properties;
	private final Clock clock;
	private final Sleeper sleeper;
	private final RandomGenerator random;
	private final PromptGovernance governance;
	private final AiFastModelProperties fastModel;
	private final Supplier<ChatClient.Builder> chatClientBuilders;

	/** 라이브 테스트가 환경 변수로 받은 주소에 같은 정책을 붙일 때 쓴다. */
	public static GovernedChatModel connected(
		final AiLlmProperties properties,
		final AiGovernanceProperties governance,
		final Clock clock
	) {
		final String apiKey = properties.apiKey() == null ? "" : properties.apiKey();
		final OpenAiChatModel model = OpenAiChatModel.builder()
			.options(OpenAiChatOptions.builder()
				.baseUrl(properties.baseUrl())
				.apiKey(apiKey)
				.model(properties.model())
				.timeout(properties.readTimeout())
				.maxRetries(0)
				.build())
			.build();
		return new GovernedChatModel(model, properties, clock, Sleeper.SYSTEM,
			() -> ThreadLocalRandom.current().nextLong(), new PromptGovernance(governance), AiFastModelProperties.none(),
			null);
	}

	@Autowired
	public GovernedChatModel(
		final OpenAiChatModel delegate,
		final AiLlmProperties properties,
		final AiGovernanceProperties governanceProperties,
		final AiFastModelProperties fastModel,
		final Clock clock,
		final ObjectProvider<ChatClient.Builder> chatClients
	) {
		this(delegate, properties, clock, Sleeper.SYSTEM, () -> ThreadLocalRandom.current().nextLong(),
			new PromptGovernance(governanceProperties), fastModel, chatClients::getObject);
	}

	public GovernedChatModel(
		final ChatModel delegate,
		final AiLlmProperties properties,
		final Clock clock,
		final Sleeper sleeper,
		final RandomGenerator random,
		final PromptGovernance governance,
		final AiFastModelProperties fastModel
	) {
		this(delegate, properties, clock, sleeper, random, governance, fastModel, null);
	}

	public GovernedChatModel(
		final ChatModel delegate,
		final AiLlmProperties properties,
		final Clock clock,
		final Sleeper sleeper,
		final RandomGenerator random,
		final PromptGovernance governance,
		final AiFastModelProperties fastModel,
		final Supplier<ChatClient.Builder> chatClientBuilders
	) {
		this.delegate = delegate;
		this.properties = properties;
		this.clock = clock;
		this.sleeper = sleeper;
		this.random = random;
		this.governance = governance;
		this.fastModel = fastModel;
		this.chatClientBuilders = chatClientBuilders;
	}

	@Override
	public ChatResponse call(final Prompt prompt) {
		final String systemPrompt = AiPrompt.system(prompt);
		final String userPrompt = AiPrompt.user(prompt).getText();
		if (systemPrompt == null || systemPrompt.isBlank() || userPrompt == null || userPrompt.isBlank()) {
			throw new IllegalArgumentException("지시문과 처리할 내용은 비어 있을 수 없다");
		}
		if (!properties.isConfigured() || !isHttpUrl(properties.baseUrl())) {
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}

		final AiFeature feature = AiPrompt.feature(prompt);
		final String model = fastModel.modelFor(feature, properties.model());
		final PreparedPrompt prepared = governance.prepare(feature, model, systemPrompt, userPrompt);
		final Map<String, Object> jsonSchema = AiPrompt.schema(prompt);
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
				return readContent(delegate.call(outbound(prepared, jsonSchema, attemptTimeout)), prepared.model());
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
					log.warn("LLM 호출이 거절되었습니다. status={}, providerCode={}, providerType={}, model={}",
                        serviceException.statusCode(), safeErrorIdentifier(serviceException.code().orElse(null)),
                        safeErrorIdentifier(serviceException.type().orElse(null)), prepared.model());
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

	/**
	 * 바깥에서 받은 도구로 챗봇 응답을 스트리밍한다. 도구 반복은 이 메서드 안에서 한 번만 돈다.
	 * 구체 도구는 이 클래스가 만들지 않고, 호출부가 넘긴 목록만 쓴다.
	 */
	public void streamWithTools(
		final String system,
		final List<Message> history,
		final String user,
		final AiFeature feature,
		final List<ToolCallback> tools,
		final Map<String, Object> toolContext,
		final Duration timeout,
		final Consumer<String> onDelta
	) {
		if (!properties.isConfigured() || !isHttpUrl(properties.baseUrl())) {
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}
		if (chatClientBuilders == null) {
			throw new IllegalStateException("도구 호출용 ChatClient가 없다");
		}
		final String model = fastModel.modelFor(feature, properties.model());
		chatClientBuilders.get()
			.build()
			.prompt()
			.system(system)
			.messages(history == null ? List.of() : history)
			.user(user)
			.tools(tools == null ? List.of() : tools)
			.toolContext(toolContext == null ? Map.of() : toolContext)
			.options(OpenAiChatOptions.builder().model(model))
			.stream()
			.content()
			.timeout(timeout)
			.doOnNext(onDelta)
			.blockLast();
	}

	/** 도구 반복의 한 회차다. 여기서 도구를 다시 붙이면 같은 도구가 두 번 실행된다. */
	@Override
	public Flux<ChatResponse> stream(final Prompt prompt) {
		return delegate.stream(prompt);
	}

	@Override
	public ChatOptions getOptions() {
		return delegate.getOptions();
	}

	private static Prompt outbound(final PreparedPrompt prepared, final Map<String, Object> jsonSchema, final Duration timeout) {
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

	private static ChatResponse readContent(final ChatResponse response, final String model) {
		final String text = AiPrompt.text(response);
		if (text.isBlank()) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
			log.info("LLM 사용량: model={}, promptTokens={}, completionTokens={}, totalTokens={}",
				model,
				response.getMetadata().getUsage().getPromptTokens(),
				response.getMetadata().getUsage().getCompletionTokens(),
				response.getMetadata().getUsage().getTotalTokens());
		}
		return response;
	}

    // No response body, prompt, headers or arbitrary exception messages in operational logs.
    private static String safeErrorIdentifier(String value) {
        if (value == null || !value.matches("[A-Za-z][A-Za-z0-9_.-]{0,63}")
                || value.toLowerCase(Locale.ROOT).startsWith("sk-")) return "UNKNOWN";
        return value;
    }

	private static boolean isHttpUrl(final String baseUrl) {
		if (baseUrl == null || baseUrl.isBlank()) {
			return false;
		}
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
