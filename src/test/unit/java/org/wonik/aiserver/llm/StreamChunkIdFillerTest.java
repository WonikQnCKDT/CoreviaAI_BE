package org.wonik.aiserver.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

import com.sun.net.httpserver.HttpServer;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** 실제 OpenAI 클라이언트를 가짜 스트리밍 서버에 붙여, 필수 항목이 빠진 Haiku 응답도 읽히고 빈 도구 조건은 고쳐 보내는지 확인한다. */
class StreamChunkIdFillerTest {

	private static final String REQUESTED_MODEL = "model-haiku";
	private static final StreamChunkIdFiller.Defaults DEFAULTS =
		new StreamChunkIdFiller.Defaults("chatcmpl-fallback", REQUESTED_MODEL, 1_700_000_000L);
	private static final Duration LIMIT = Duration.ofSeconds(10);

	/** 2026-12-26 BizRouter에서 실제로 받은 Haiku 응답. 마지막 사용량 조각에만 id·model·created·object가 있다. */
	private static final List<String> HAIKU_RAW_CHUNKS = List.of(
		"{\"choices\":[{\"delta\":{\"content\":\"Hi there!\"},\"finish_reason\":null,\"index\":0}]}",
		"{\"choices\":[{\"delta\":{\"tool_calls\":[{\"function\":{\"arguments\":\"\",\"name\":\"search_tasks\"},"
			+ "\"id\":\"toolu_01\",\"index\":0,\"type\":\"function\"}]},\"finish_reason\":null,\"index\":0}]}",
		"{\"choices\":[{\"delta\":{\"tool_calls\":[{\"function\":{\"arguments\":\"\"},\"index\":0}]},"
			+ "\"finish_reason\":null,\"index\":0}]}",
		"{\"choices\":[{\"delta\":{\"tool_calls\":[{\"function\":{\"arguments\":\"{\\\"proje\"},\"index\":0}]},"
			+ "\"finish_reason\":null,\"index\":0}]}",
		"{\"choices\":[{\"delta\":{\"tool_calls\":[{\"function\":{\"arguments\":\"ctId\\\": \"},\"index\":0}]},"
			+ "\"finish_reason\":null,\"index\":0}]}",
		"{\"choices\":[{\"delta\":{\"tool_calls\":[{\"function\":{\"arguments\":\"27}\"},\"index\":0}]},"
			+ "\"finish_reason\":null,\"index\":0}]}",
		"{\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\",\"index\":0,"
			+ "\"native_finish_reason\":\"tool_use\"}]}",
		"{\"choices\":[],\"created\":1798261119,\"id\":\"anthropic-5b18ac67\","
			+ "\"model\":\"anthropic/claude-haiku-5.5\",\"object\":\"chat.completion.chunk\","
			+ "\"usage\":{\"cache_creation_input_tokens\":0,\"cache_read_input_tokens\":0,\"completion_tokens\":57,"
			+ "\"cost\":0.097157,\"prompt_tokens\":393,"
			+ "\"prompt_tokens_details\":{\"cache_write_1h_tokens\":0,\"cached_tokens\":0},"
			+ "\"thinking_tokens\":null,\"total_tokens\":450}}",
		"[DONE]");

	private HttpServer server;
	private volatile List<String> chunks = List.of();
	private volatile String receivedBody = "";

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/chat/completions", exchange -> {
			receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "text/event-stream; charset=utf-8");
			exchange.sendResponseHeaders(200, 0);
			for (final String chunk : chunks) {
				exchange.getResponseBody().write(("data: " + chunk + "\n\n").getBytes(StandardCharsets.UTF_8));
				exchange.getResponseBody().flush();
			}
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	@Test
	@DisplayName("보정이 없으면 실제 Haiku 응답을 클라이언트가 거절한다")
	void clientRejectsHaikuResponseWhenNotFilled() {
		chunks = HAIKU_RAW_CHUNKS;

		assertThatThrownBy(() -> stream(model(false)))
			.hasStackTraceContaining("OpenAIInvalidDataException");
	}

	@Test
	@DisplayName("실제 Haiku 응답에서 글자와 나뉘어 온 도구 호출을 모두 읽는다")
	void readsHaikuResponse() {
		chunks = HAIKU_RAW_CHUNKS;

		final List<ChatResponse> responses = stream(model(true));

		assertThat(textOf(responses)).isEqualTo("Hi there!");
		assertThat(toolCallsOf(responses)).singleElement().satisfies(toolCall -> {
			assertThat(toolCall.id()).isEqualTo("toolu_01");
			assertThat(toolCall.name()).isEqualTo("search_tasks");
			assertThat(toolCall.arguments()).isEqualTo("{\"projectId\": 27}");
		});
	}

	@Test
	@DisplayName("choices만 온 조각도 순서대로 읽고, 한 답변의 조각은 같은 id와 요청한 모델 이름을 쓴다")
	void readsChunksWithOnlyChoices() {
		chunks = List.of(textChunk("", "안녕"), textChunk("", "하세요"), stopChunk(""), "[DONE]");

		final List<ChatResponse> responses = stream(model(true));

		assertThat(textOf(responses)).isEqualTo("안녕하세요");
		assertThat(responses).hasSizeGreaterThan(1);
		assertThat(responses.stream().map(response -> response.getMetadata().getId()).distinct().toList())
			.singleElement().asString().startsWith("chatcmpl-");
		assertThat(responses.get(0).getMetadata().getModel()).isEqualTo(REQUESTED_MODEL);
	}

	@Test
	@DisplayName("필수 항목이 모두 있는 응답은 원래 값을 그대로 쓴다")
	void keepsOriginalValues() {
		final String fields = "\"id\":\"chatcmpl-sol\",\"object\":\"chat.completion.chunk\",\"created\":1,"
			+ "\"model\":\"model-sol\",";
		chunks = List.of(textChunk(fields, "답"), stopChunk(fields), "[DONE]");

		final List<ChatResponse> responses = stream(model(true));

		assertThat(textOf(responses)).isEqualTo("답");
		assertThat(responses).allSatisfy(response ->
			assertThat(response.getMetadata().getId()).isEqualTo("chatcmpl-sol"));
		assertThat(responses.get(0).getMetadata().getModel()).isEqualTo("model-sol");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"data: {\"choices\":[]}",
		"data:{\"choices\":[]}",
		"data: {\"id\":null,\"model\":null,\"object\":null,\"created\":null,\"choices\":[]}",
		"data: {\"id\":\"\",\"model\":\"\",\"object\":\"\",\"choices\":[]}",
		"data: {\"id\":\" \",\"model\":\" \",\"object\":\" \",\"choices\":[]}"
	})
	@DisplayName("필수 항목이 없거나 null이거나 비어 있으면 채운다")
	void fillsMissingFields(final String line) {
		assertThat(StreamChunkIdFiller.fillMissing(line, DEFAULTS))
			.startsWith("data: {")
			.contains("\"id\":\"chatcmpl-fallback\"")
			.contains("\"model\":\"model-haiku\"")
			.contains("\"object\":\"chat.completion.chunk\"")
			.contains("\"created\":1700000000");
	}

	@Test
	@DisplayName("일부만 빠졌으면 빠진 항목만 채우고 있는 값은 바꾸지 않는다")
	void fillsOnlyMissingField() {
		final String line = "data: {\"id\":\"chatcmpl-sol\",\"object\":\"chat.completion.chunk\",\"created\":1,"
			+ "\"choices\":[]}";

		assertThat(StreamChunkIdFiller.fillMissing(line, DEFAULTS))
			.contains("\"id\":\"chatcmpl-sol\"")
			.contains("\"created\":1,")
			.contains("\"model\":\"model-haiku\"");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"",
		": keep-alive",
		"event: message",
		"data: [DONE]",
		"data: {깨진 JSON",
		"data: {\"error\":{\"message\":\"한도 초과\"}}",
		"data: {\"id\":\"chatcmpl-sol\",\"object\":\"chat.completion.chunk\",\"created\":1,"
			+ "\"model\":\"model-sol\",\"choices\":[]}"
	})
	@DisplayName("채울 필요가 없거나 답변 조각이 아닌 줄은 바꾸지 않는다")
	void leavesOtherLinesUntouched(final String line) {
		assertThat(StreamChunkIdFiller.fillMissing(line, DEFAULTS)).isEqualTo(line);
	}

	@ParameterizedTest
	@ValueSource(strings = {"\"arguments\":\"\"", "\"arguments\":\" \"", "\"arguments\":null"})
	@DisplayName("조건 없이 부른 도구의 빈 arguments는 {}로 바꾼다")
	void fillsEmptyToolArguments(final String arguments) {
		assertThat(StreamChunkIdFiller.fillToolArguments(requestWith(arguments)))
			.contains("\"arguments\":\"{}\"")
			.contains("\"name\":\"search_projects\"")
			.contains("\"tool_call_id\":\"toolu_01\"");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"",
		"{깨진 JSON \"tool_calls\"",
		"{\"model\":\"model-haiku\",\"messages\":[{\"role\":\"user\",\"content\":\"질문\"}]}",
		"{\"messages\":[{\"role\":\"assistant\",\"tool_calls\":[{\"id\":\"call_1\",\"type\":\"function\","
			+ "\"function\":{\"name\":\"search_tasks\",\"arguments\":\"{\\\"projectId\\\": 27}\"}}]}]}"
	})
	@DisplayName("도구 조건이 있거나 도구 호출이 없는 요청은 바꾸지 않는다")
	void leavesOtherRequestsUntouched(final String requestJson) {
		assertThat(StreamChunkIdFiller.fillToolArguments(requestJson)).isEqualTo(requestJson);
	}

	@Test
	@DisplayName("서버에는 빈 arguments가 {}로 바뀐 요청이 도착한다")
	void sendsFilledToolArguments() throws IOException {
		chunks = List.of("[DONE]");
		final OkHttpClient client = new OkHttpClient.Builder().addInterceptor(new StreamChunkIdFiller()).build();
		final Request request = new Request.Builder()
			.url("http://127.0.0.1:" + server.getAddress().getPort() + "/chat/completions")
			.post(RequestBody.create(requestWith("\"arguments\":\"\"").getBytes(StandardCharsets.UTF_8),
				MediaType.parse("application/json")))
			.build();

		try (Response response = client.newCall(request).execute()) {
			assertThat(response.code()).isEqualTo(200);
		}
		assertThat(receivedBody).contains("\"arguments\":\"{}\"").contains("내 프로젝트 알려줘");
	}

	private static String requestWith(final String arguments) {
		return "{\"model\":\"model-haiku\",\"messages\":["
			+ "{\"role\":\"user\",\"content\":\"내 프로젝트 알려줘\"},"
			+ "{\"role\":\"assistant\",\"tool_calls\":[{\"id\":\"toolu_01\",\"type\":\"function\","
			+ "\"function\":{\"name\":\"search_projects\"," + arguments + "}}]},"
			+ "{\"role\":\"tool\",\"tool_call_id\":\"toolu_01\",\"content\":\"[]\"}]}";
	}

	private OpenAiChatModel model(final boolean fillMissing) {
		final OpenAiChatModel.Builder builder = OpenAiChatModel.builder()
			.options(OpenAiChatOptions.builder()
				.baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
				.apiKey("test-key")
				.model(REQUESTED_MODEL)
				.timeout(LIMIT)
				.maxRetries(0)
				.build());
		if (fillMissing) {
			builder.httpClientBuilderCustomizer(new StreamChunkIdFiller());
		}
		return builder.build();
	}

	private static List<ChatResponse> stream(final OpenAiChatModel model) {
		return model.stream(new Prompt("질문")).collectList().block(LIMIT);
	}

	private static String textOf(final List<ChatResponse> responses) {
		return responses.stream()
			.flatMap(response -> response.getResults().stream())
			.map(generation -> generation.getOutput().getText())
			.filter(Objects::nonNull)
			.collect(Collectors.joining());
	}

	private static List<AssistantMessage.ToolCall> toolCallsOf(final List<ChatResponse> responses) {
		return responses.stream()
			.flatMap(response -> response.getResults().stream())
			.flatMap(generation -> generation.getOutput().getToolCalls().stream())
			.toList();
	}

	private static String textChunk(final String fields, final String text) {
		return "{" + fields + "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"" + text + "\"},"
			+ "\"finish_reason\":null}]}";
	}

	private static String stopChunk(final String fields) {
		return "{" + fields + "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}";
	}
}
