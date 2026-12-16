package org.wonik.aiserver.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.Sleeper;
import org.wonik.support.MutableClock;

import com.sun.net.httpserver.HttpServer;

import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GovernedChatModelTest {

	private static final String OK_BODY =
		"{\"id\":\"chatcmpl-test\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"model-a\","
			+ "\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"초안 JSON\"},"
			+ "\"finish_reason\":\"stop\"}]}";
	private static final String API_KEY = "test-key-123";

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final MutableClock clock = new MutableClock(Instant.parse("2026-11-26T00:00:00Z"));
	/** 재시도 사이에 쉰 시간을 기록하고, 진짜로 기다리는 대신 가짜 시계만 앞으로 보낸다. */
	private final List<Duration> sleeps = new ArrayList<>();
	private final Sleeper sleeper = duration -> {
		sleeps.add(duration);
		clock.advance(duration);
	};

	private FakeLlmServer server;

	@BeforeEach
	void startServer() throws IOException {
		server = new FakeLlmServer();
	}

	@AfterEach
	void stopServer() {
		server.stop();
	}

	@Test
	@DisplayName("정상 응답이면 답 글자를 돌려주고, 요청에 모델·메시지·키가 담긴다")
	void success() {
		server.reply(200, OK_BODY);

		final String answer = ask(defaultClient(2), "역할 지시", "처리할 내용");

		assertThat(answer).isEqualTo("초안 JSON");
		assertThat(server.calls()).isEqualTo(1);
		assertThat(sleeps).isEmpty();
		assertThat(server.lastAuthorization()).isEqualTo("Bearer " + API_KEY);
		final JsonNode sent = jsonMapper.readTree(server.requestBodies().get(0));
		assertThat(sent.path("model").asString()).isEqualTo("model-a");
		assertThat(sent.path("stream").asBoolean()).isFalse();
		assertThat(sent.path("messages").path(0).path("role").asString()).isEqualTo("system");
		assertThat(sent.path("messages").path(0).path("content").asString()).isEqualTo("역할 지시");
		assertThat(sent.path("messages").path(1).path("role").asString()).isEqualTo("user");
		assertThat(sent.path("messages").path(1).path("content").asString()).isEqualTo("처리할 내용");
		assertThat(sent.has("format")).isFalse();
		assertThat(sent.has("response_format")).isFalse();
	}

	@Test
	@DisplayName("스키마를 넘기면 format과 response_format을 더하고, 이름은 task_elaboration이다")
	void schemaAddsFormatAndResponseFormat() {
		server.reply(200, OK_BODY);
		final java.util.Map<String, Object> schema = java.util.Map.of("type", "object");

		ask(defaultClient(0), AiFeature.TASK_ELABORATION, "역할", "내용", schema);

		final JsonNode sent = jsonMapper.readTree(server.requestBodies().get(0));
		assertThat(sent.path("format").path("type").asString()).isEqualTo("object");
		assertThat(sent.path("response_format").path("type").asString()).isEqualTo("json_schema");
		assertThat(sent.path("response_format").path("json_schema").path("name").asString()).isEqualTo("task_elaboration");
		assertThat(sent.path("response_format").path("json_schema").path("schema").path("type").asString()).isEqualTo("object");
		assertThat(sent.path("messages").path(1).path("content").asString()).isEqualTo("내용");
	}

	@Test
	@DisplayName("주소 끝에 슬래시가 있어도 호출된다")
	void trailingSlashInBaseUrl() {
		server.reply(200, OK_BODY);
		final GovernedChatModel client = client(
			props(server.baseUrl() + "/", API_KEY, 0, Duration.ofSeconds(2), Duration.ofSeconds(10)));

		assertThat(ask(client, "s", "u")).isEqualTo("초안 JSON");
	}

	@Test
	@DisplayName("키가 비어 있으면 Authorization 머리말을 보내지 않는다")
	void noAuthorizationWithoutKey() {
		server.reply(200, OK_BODY);
		final GovernedChatModel client = client(
			props(server.baseUrl(), "", 0, Duration.ofSeconds(2), Duration.ofSeconds(10)));

		ask(client, "s", "u");

		assertThat(server.lastAuthorization()).isNull();
	}

	@Test
	@DisplayName("503이 두 번 나온 뒤 성공하면 재시도해서 성공하고, 쉬는 시간은 늘어난다")
	void retriesThenSucceeds() {
		server.reply(503, "busy");
		server.reply(503, "busy");
		server.reply(200, OK_BODY);

		final String answer = ask(defaultClient(2), "s", "u");

		assertThat(answer).isEqualTo("초안 JSON");
		assertThat(server.calls()).isEqualTo(3);
		assertThat(sleeps).containsExactly(Duration.ofMillis(100), Duration.ofMillis(200));
	}

	@Test
	@DisplayName("429·502·503·504는 모두 일시 오류로 보고 재시도한다")
	void retriesAllTransientStatuses() {
		server.reply(429, "x");
		server.reply(502, "x");
		server.reply(503, "x");
		server.reply(504, "x");
		server.reply(200, OK_BODY);

		assertThat(ask(defaultClient(4), "s", "u")).isEqualTo("초안 JSON");
		assertThat(server.calls()).isEqualTo(5);
		assertThat(sleeps).hasSize(4);
	}

	@Test
	@DisplayName("계속 503이면 처음 1번 + 재시도 2번만 하고 503(AI_NOT_READY)")
	void givesUpAfterMaxRetries() {
		server.reply(503, "busy");

		assertErrorCode(() -> ask(defaultClient(2), "s", "u"), ErrorCode.AI_NOT_READY);

		assertThat(server.calls()).isEqualTo(3);
		assertThat(sleeps).hasSize(2);
	}

	@Test
	@DisplayName("재시도 횟수가 0이면 한 번만 시도한다")
	void noRetriesWhenMaxRetriesIsZero() {
		server.reply(503, "busy");

		assertErrorCode(() -> ask(defaultClient(0), "s", "u"), ErrorCode.AI_NOT_READY);

		assertThat(server.calls()).isEqualTo(1);
		assertThat(sleeps).isEmpty();
	}

	@Test
	@DisplayName("400 같은 요청 오류는 재시도하지 않고 바로 실패하며, 응답 본문과 키는 오류에 담기지 않는다")
	void doesNotRetryClientErrors() {
		server.reply(400, "SECRET-BODY-xyz");

		assertThatThrownBy(() -> ask(defaultClient(2), "s", "u"))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.AI_NOT_READY);
		assertThatThrownBy(() -> ask(defaultClient(2), "s", "u"))
			.hasMessageNotContaining("SECRET-BODY-xyz")
			.hasMessageNotContaining(API_KEY)
			.hasNoCause();

		assertThat(server.calls()).isEqualTo(2);
		assertThat(sleeps).isEmpty();
	}

	@Test
	@DisplayName("응답을 기다리다 시간이 지나면 재시도 없이 504(AI_TIMEOUT)")
	void readTimeoutIsNotRetried() {
		// 진짜 시간이 필요한 유일한 시험: 서버가 0.6초 뒤에 답하고, 클라이언트는 0.1초만 기다린다
		server.reply(200, OK_BODY, 600);
		final GovernedChatModel client = client(
			props(server.baseUrl(), API_KEY, 2, Duration.ofMillis(100), Duration.ofSeconds(10)));

		assertErrorCode(() -> ask(client, "s", "u"), ErrorCode.AI_TIMEOUT);

		assertThat(server.calls()).isEqualTo(1);
		assertThat(sleeps).isEmpty();
	}

	@Test
	@DisplayName("재시도까지 합친 전체 제한 시간을 넘기게 되면 504(AI_TIMEOUT)")
	void overallDeadlineExceeded() {
		server.reply(503, "busy");
		final GovernedChatModel client = client(
			props(server.baseUrl(), API_KEY, 5, Duration.ofSeconds(2), Duration.ofMillis(250)));

		assertErrorCode(() -> ask(client, "s", "u"), ErrorCode.AI_TIMEOUT);

		// 첫 대기(100ms)는 마감 안이라 쉬고, 두 번째 대기(200ms)는 남은 150ms보다 길어서 포기한다
		assertThat(server.calls()).isEqualTo(2);
		assertThat(sleeps).containsExactly(Duration.ofMillis(100));
	}

	@Test
	@DisplayName("서버에 연결할 수 없으면 재시도한 뒤 503(AI_NOT_READY)")
	void connectionRefused() throws IOException {
		final String deadUrl = "http://127.0.0.1:" + freePort();
		final GovernedChatModel client = client(
			props(deadUrl, API_KEY, 2, Duration.ofSeconds(2), Duration.ofSeconds(10)));

		assertErrorCode(() -> ask(client, "s", "u"), ErrorCode.AI_NOT_READY);

		assertThat(sleeps).hasSize(2);
	}

	@Test
	@DisplayName("응답 모양이 이상하면(JSON 아님·choices 없음·content null·공백) 재시도 없이 502")
	void malformedResponses() {
		server.reply(200, "JSON이 아님");
		server.reply(200, "{\"choices\":[]}");
		server.reply(200, "{\"choices\":[{\"message\":{\"content\":null}}]}");
		server.reply(200, "{\"choices\":[{\"message\":{\"content\":\"   \"}}]}");
		final GovernedChatModel client = defaultClient(2);

		for (int i = 0; i < 4; i++) {
			assertErrorCode(() -> ask(client, "s", "u"), ErrorCode.AI_GENERATION_FAILED);
		}

		assertThat(server.calls()).isEqualTo(4);
		assertThat(sleeps).isEmpty();
	}

	@Test
	@DisplayName("주소나 모델이 비어 있으면 서버를 부르지 않고 503(AI_NOT_READY)")
	void notConfigured() {
		final GovernedChatModel noUrl = client(
			props(null, API_KEY, 2, Duration.ofSeconds(2), Duration.ofSeconds(10)));
		final GovernedChatModel blankUrl = client(
			props("  ", API_KEY, 2, Duration.ofSeconds(2), Duration.ofSeconds(10)));

		assertErrorCode(() -> ask(noUrl, "s", "u"), ErrorCode.AI_NOT_READY);
		assertErrorCode(() -> ask(blankUrl, "s", "u"), ErrorCode.AI_NOT_READY);

		assertThat(server.calls()).isZero();
	}

	@Test
	@DisplayName("주소 형식이 잘못되면(스킴 없음·http 아님·호스트 없음) 서버를 부르지 않고 503(AI_NOT_READY)")
	void invalidBaseUrl() {
		for (final String url : List.of("llm.example", "ftp://llm.example", "file:///etc/passwd", "http://")) {
			final GovernedChatModel client = client(
				props(url, API_KEY, 2, Duration.ofSeconds(2), Duration.ofSeconds(10)));

			assertErrorCode(() -> ask(client, "s", "u"), ErrorCode.AI_NOT_READY);
		}

		assertThat(server.calls()).isZero();
	}

	@Test
	@DisplayName("지시문이 null이거나 처리할 내용이 비어 있으면 서버를 부르지 않고 거부")
	void rejectsEmptyPrompts() {
		final GovernedChatModel client = defaultClient(2);

		assertThatThrownBy(() -> ask(client, null, "u")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ask(client, "s", null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ask(client, "s", "  ")).isInstanceOf(IllegalArgumentException.class);

		assertThat(server.calls()).isZero();
	}

	private static void assertErrorCode(final ThrowingCallable call, final ErrorCode expected) {
		assertThatThrownBy(call)
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(expected);
	}

	private AiLlmProperties props(final String baseUrl, final String apiKey, final int maxRetries,
		final Duration readTimeout, final Duration overallDeadline) {
		return new AiLlmProperties(baseUrl, "model-a", apiKey, Duration.ofSeconds(1), readTimeout,
			overallDeadline, maxRetries, Duration.ofMillis(200), Duration.ofSeconds(1));
	}

	@Test
	@DisplayName("도구 스트리밍은 모델 회차를 한 번만 호출한다")
	void streamWithToolsCallsTheModelOnce() {
		final AtomicInteger modelCalls = new AtomicInteger();
		final ChatModel delegate = new ChatModel() {
			@Override
			public ChatResponse call(final Prompt prompt) {
				throw new AssertionError("동기 call");
			}

			@Override
			public Flux<ChatResponse> stream(final Prompt prompt) {
				modelCalls.incrementAndGet();
				return Flux.just(ChatModels.reply("답"));
			}
		};
		final GovernedChatModel[] self = new GovernedChatModel[1];
		self[0] = new GovernedChatModel(delegate,
			props("http://127.0.0.1:9", API_KEY, 0, Duration.ofSeconds(2), Duration.ofSeconds(10)),
			clock, sleeper, () -> 0L, new PromptGovernance(AiGovernanceProperties.internalOnly()),
			AiFastModelProperties.none(), () -> ChatClient.builder(self[0]));
		final List<String> deltas = new ArrayList<>();

		self[0].streamWithTools("역할", List.of(), "질문", AiFeature.CHAT_ASSISTANT, List.of(), Map.of(),
			Duration.ofSeconds(2), deltas::add);

		assertThat(modelCalls).hasValue(1);
		assertThat(deltas).containsExactly("답");
	}

	private GovernedChatModel client(final AiLlmProperties properties) {
		// 무작위 값은 항상 0으로 고정해 쉬는 시간을 예측 가능하게 한다(상한의 절반)
		return new GovernedChatModel(transport(properties), properties, clock, sleeper, () -> 0L,
			new PromptGovernance(AiGovernanceProperties.internalOnly()), AiFastModelProperties.none());
	}

	private static String ask(final GovernedChatModel model, final String system, final String user) {
		return ask(model, AiFeature.WBS_DRAFT, system, user);
	}

	private static String ask(final GovernedChatModel model, final AiFeature feature, final String system, final String user) {
		return AiPrompt.text(model.call(AiPrompt.of(feature, system, user)));
	}

	private static String ask(
		final GovernedChatModel model,
		final AiFeature feature,
		final String system,
		final String user,
		final java.util.Map<String, Object> schema
	) {
		return AiPrompt.text(model.call(AiPrompt.of(feature, system, user, schema)));
	}

	private static org.springframework.ai.chat.model.ChatModel transport(final AiLlmProperties properties) {
		if (!isHttp(properties.baseUrl())) {
			return prompt -> {
				throw new AssertionError("transport called");
			};
		}
		String baseUrl = properties.baseUrl().trim();
		while (baseUrl.endsWith("/")) {
			baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
		}
		final String apiKey = properties.apiKey() == null ? "" : properties.apiKey();
		return org.springframework.ai.openai.OpenAiChatModel.builder()
			.options(org.springframework.ai.openai.OpenAiChatOptions.builder()
				.baseUrl(baseUrl)
				.apiKey(apiKey)
				.model(properties.model())
				.timeout(properties.readTimeout())
				.maxRetries(0)
				.build())
			.build();
	}

	private static boolean isHttp(final String baseUrl) {
		if (baseUrl == null || baseUrl.isBlank()) {
			return false;
		}
		try {
			final java.net.URI uri = java.net.URI.create(baseUrl.trim());
			final String scheme = uri.getScheme();
			return uri.getHost() != null && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private GovernedChatModel defaultClient(final int maxRetries) {
		return client(props(server.baseUrl(), API_KEY, maxRetries, Duration.ofSeconds(2), Duration.ofSeconds(10)));
	}

	@Test
	@DisplayName("사내 모델은 소스 본문을 보내고, 이메일만 가린다")
	void internalModelKeepsSourceAndMasksEmail() {
		server.reply(200, OK_BODY);

		ask(defaultClient(0), "역할", "연락처 user@example.com\n```java\npublic class Secret {}\n```");

		final String sent = server.requestBodies().get(0);
		assertThat(sent).contains("public class Secret");
		assertThat(sent).doesNotContain("user@example.com");
		assertThat(sent).contains("****");
		assertThat(jsonMapper.readTree(sent).path("model").asString()).isEqualTo("model-a");
	}

	@Test
	@DisplayName("외부 모델에는 소스 본문 대신 메타데이터만 보내고 이메일은 가린다")
	void externalModelOmitsSourceBody() {
		server.reply(200, OK_BODY);
		final GovernedChatModel client = governedClient(AiGovernanceProperties.external("external-claude"));

		ask(client, AiFeature.WBS_DRAFT, "역할", "연락처 user@example.com\n```java\npublic class Secret {}\n```");

		final String sent = server.requestBodies().get(0);
		assertThat(sent).doesNotContain("public class Secret").doesNotContain("user@example.com");
		assertThat(sent).contains("source-omitted").contains("language=java").contains("external-claude");
	}

	@Test
	@DisplayName("닫히지 않은 코드 블록은 외부 모델로 전송하지 않는다")
	void unclosedSourceFenceIsNotSent() {
		final GovernedChatModel client = governedClient(AiGovernanceProperties.external("external-claude"));

		assertErrorCode(
			() -> ask(client, "역할", "```java\npublic class Secret {}"),
			ErrorCode.AI_SOURCE_EXPORT_BLOCKED
		);
		assertThat(server.calls()).isZero();
	}

	@Test
	@DisplayName("외부 모델 이름이 없으면 사내 모델로 보내고 소스 본문을 유지한다")
	void blankExternalModelFallsBackToInternal() {
		server.reply(200, OK_BODY);
		final GovernedChatModel client = governedClient(new AiGovernanceProperties("", "EXTERNAL", "EXTERNAL"));

		ask(client, "역할", "```java\npublic class Secret {}\n```");

		final String sent = server.requestBodies().get(0);
		assertThat(sent).contains("public class Secret");
		assertThat(jsonMapper.readTree(sent).path("model").asString()).isEqualTo("model-a");
	}

	@Test
	@DisplayName("경량 모델 목록에 있는 KB 질의응답은 경량 모델로 보낸다")
	void kbAnswerUsesFastModel() {
		server.reply(200, OK_BODY);
		final GovernedChatModel client = fastModelClient(new AiFastModelProperties("model-haiku", Set.of(AiFeature.KB_ANSWER)));

		ask(client, AiFeature.KB_ANSWER, "역할", "질문");

		assertThat(jsonMapper.readTree(server.requestBodies().get(0)).path("model").asString()).isEqualTo("model-haiku");
	}

	@Test
	@DisplayName("경량 모델 목록에 없는 초안 생성은 기본 모델로 보낸다")
	void draftKeepsDefaultModel() {
		server.reply(200, OK_BODY);
		final GovernedChatModel client = fastModelClient(new AiFastModelProperties("model-haiku", Set.of(AiFeature.KB_ANSWER)));

		ask(client, AiFeature.WBS_DRAFT, "역할", "요구사항");

		assertThat(jsonMapper.readTree(server.requestBodies().get(0)).path("model").asString()).isEqualTo("model-a");
	}

	private GovernedChatModel fastModelClient(final AiFastModelProperties fastModel) {
		final AiLlmProperties properties = props(server.baseUrl(), API_KEY, 0, Duration.ofSeconds(2), Duration.ofSeconds(10));
		return new GovernedChatModel(transport(properties), properties, clock, sleeper, () -> 0L,
			new PromptGovernance(AiGovernanceProperties.internalOnly()), fastModel);
	}

	private GovernedChatModel governedClient(final AiGovernanceProperties governance) {
		final AiLlmProperties properties = props(server.baseUrl(), API_KEY, 0, Duration.ofSeconds(2), Duration.ofSeconds(10));
		return new GovernedChatModel(transport(properties), properties, clock, sleeper, () -> 0L,
			new PromptGovernance(governance), AiFastModelProperties.none());
	}

	private static int freePort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
			return socket.getLocalPort();
		}
	}

	/** 이 컴퓨터 안에서만 잠깐 뜨는 가짜 LLM 서버. 준비해 둔 답을 순서대로 돌려주고, 마지막 답은 반복한다. */
	private static final class FakeLlmServer {

		private record Reply(int status, String body, long delayMillis) {
		}

		private final HttpServer httpServer;
		private final List<Reply> replies = new CopyOnWriteArrayList<>();
		private final AtomicInteger calls = new AtomicInteger();
		private final List<String> requestBodies = Collections.synchronizedList(new ArrayList<>());
		private volatile String lastAuthorization;

		FakeLlmServer() throws IOException {
			httpServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			httpServer.createContext("/chat/completions", exchange -> {
				final int index = calls.getAndIncrement();
				requestBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				lastAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
				final Reply reply = replies.get(Math.min(index, replies.size() - 1));
				try {
					if (reply.delayMillis() > 0) {
						Thread.sleep(reply.delayMillis());
					}
					final byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
					exchange.getResponseHeaders().add("Content-Type", "application/json");
					exchange.sendResponseHeaders(reply.status(), bytes.length);
					exchange.getResponseBody().write(bytes);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} catch (IOException e) {
					// 클라이언트가 기다리다 먼저 끊은 경우(시간 초과 시험)라서 무시한다
				} finally {
					exchange.close();
				}
			});
			httpServer.start();
		}

		void reply(final int status, final String body) {
			reply(status, body, 0);
		}

		void reply(final int status, final String body, final long delayMillis) {
			replies.add(new Reply(status, body, delayMillis));
		}

		String baseUrl() {
			return "http://127.0.0.1:" + httpServer.getAddress().getPort();
		}

		int calls() {
			return calls.get();
		}

		List<String> requestBodies() {
			return requestBodies;
		}

		String lastAuthorization() {
			return lastAuthorization;
		}

		void stop() {
			httpServer.stop(0);
		}
	}
}
