package org.wonik.aiserver.llm;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.stereotype.Component;

import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import okio.BufferedSource;
import okio.ForwardingSource;
import okio.Okio;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * BizRouter의 Claude Haiku와 OpenAI 클라이언트가 서로 거절하는 두 곳을 메운다.
 * <ul>
 * <li>응답: 스트리밍 조각에 빠진 필수 항목({@code id}, {@code model}, {@code created}, {@code object})을 채운다.
 * Haiku는 마지막 사용량 조각을 뺀 나머지에 {@code choices}만 담아 보내는데, 클라이언트는 이 항목이 없으면 거절한다.</li>
 * <li>요청: 조건 없이 부른 도구의 빈 {@code arguments}를 {@code {}}로 바꾼다.
 * Haiku는 조건이 없으면 빈 글자를 보내는데, 대화 기록에 그대로 담아 돌려보내면 BizRouter가 거절한다.</li>
 * </ul>
 * 이미 값이 있는 요청·응답(SOL)과 스트리밍이 아닌 응답은 그대로 통과시킨다.
 */
@Component
public class StreamChunkIdFiller implements OpenAiHttpClientBuilderCustomizer, Interceptor {

	private static final String DATA_PREFIX = "data:";
	private static final String CHUNK_OBJECT = "chat.completion.chunk";
	private static final String UNKNOWN_MODEL = "unknown";
	private static final String EMPTY_ARGUMENTS = "{}";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Override
	public void customize(final SpringAiOpenAiHttpClient.Builder builder) {
		builder.interceptor(this);
	}

	@Override
	public Response intercept(final Chain chain) throws IOException {
		final String sent = readText(chain.request().body());
		final Response response = chain.proceed(withToolArguments(chain.request(), sent));
		final ResponseBody body = response.body();
		if (body == null || !isEventStream(body.contentType())) {
			return response;
		}
		// 한 응답의 조각은 모두 같은 값을 써야 하나의 답변으로 묶인다.
		final Defaults defaults = new Defaults(
			"chatcmpl-" + UUID.randomUUID(),
			requestedModel(sent),
			Instant.now().getEpochSecond());
		final BufferedSource filled = Okio.buffer(new FillingSource(body.source(), defaults));
		return response.newBuilder()
			.removeHeader("Content-Length")
			.body(ResponseBody.create(filled, body.contentType(), -1L))
			.build();
	}

	private static boolean isEventStream(final MediaType contentType) {
		return contentType != null
			&& "text".equalsIgnoreCase(contentType.type())
			&& "event-stream".equalsIgnoreCase(contentType.subtype());
	}

	/** 요청 본문을 글자로 읽는다. 두 번 읽을 수 없는 요청이면 빈 글자를 돌려주고 원래 요청을 그대로 보낸다. */
	private static String readText(final RequestBody requestBody) {
		if (requestBody == null || requestBody.isOneShot() || requestBody.isDuplex()) {
			return "";
		}
		try {
			final Buffer copy = new Buffer();
			requestBody.writeTo(copy);
			return copy.readUtf8();
		} catch (IOException exception) {
			return "";
		}
	}

	private static Request withToolArguments(final Request request, final String sent) {
		final String filled = fillToolArguments(sent);
		if (filled.equals(sent)) {
			return request;
		}
		return request.newBuilder()
			.method(request.method(),
				RequestBody.create(filled.getBytes(StandardCharsets.UTF_8), request.body().contentType()))
			.build();
	}

	/** 대화 기록에 담긴 도구 호출의 빈 arguments만 {}로 바꾼다. 바꿀 것이 없으면 받은 글자를 그대로 돌려준다. */
	static String fillToolArguments(final String requestJson) {
		if (!requestJson.contains("\"tool_calls\"")) {
			return requestJson;
		}
		try {
			final JsonNode root = JSON.readTree(requestJson);
			boolean changed = false;
			for (final JsonNode message : root.path("messages")) {
				for (final JsonNode toolCall : message.path("tool_calls")) {
					if (toolCall.path("function") instanceof ObjectNode function) {
						changed |= putIfMissing(function, "arguments", EMPTY_ARGUMENTS);
					}
				}
			}
			return changed ? JSON.writeValueAsString(root) : requestJson;
		} catch (JacksonException exception) {
			return requestJson;
		}
	}

	/** 요청에 적어 보낸 모델 이름을 읽는다. 읽을 수 없으면 unknown을 쓴다. */
	private static String requestedModel(final String sent) {
		try {
			final JsonNode model = JSON.readTree(sent).path("model");
			return isFilled(model) ? model.asString() : UNKNOWN_MODEL;
		} catch (JacksonException exception) {
			return UNKNOWN_MODEL;
		}
	}

	/** 한 줄에서 빠진 항목만 채운다. 답변 조각이 아닌 줄([DONE], 빈 줄 등)은 바꾸지 않는다. */
	static String fillMissing(final String line, final Defaults defaults) {
		if (!line.startsWith(DATA_PREFIX)) {
			return line;
		}
		final String payload = line.substring(DATA_PREFIX.length()).strip();
		if (!payload.startsWith("{")) {
			return line;
		}
		try {
			if (!(JSON.readTree(payload) instanceof ObjectNode chunk) || !chunk.has("choices")) {
				return line;
			}
			boolean changed = putIfMissing(chunk, "id", defaults.id());
			changed |= putIfMissing(chunk, "model", defaults.model());
			changed |= putIfMissing(chunk, "object", CHUNK_OBJECT);
			if (!chunk.path("created").isNumber()) {
				chunk.put("created", defaults.created());
				changed = true;
			}
			return changed ? DATA_PREFIX + " " + JSON.writeValueAsString(chunk) : line;
		} catch (JacksonException exception) {
			// 읽을 수 없는 줄은 그대로 넘겨 OpenAI 클라이언트가 원래 방식대로 처리하게 한다.
			return line;
		}
	}

	private static boolean putIfMissing(final ObjectNode node, final String field, final String value) {
		if (isFilled(node.path(field))) {
			return false;
		}
		node.put(field, value);
		return true;
	}

	private static boolean isFilled(final JsonNode value) {
		return value.isString() && !value.asString().isBlank();
	}

	/** 빠진 항목에 넣을 값. 응답 하나마다 한 번 만든다. */
	record Defaults(String id, String model, long created) {
	}

	/** 전체 응답을 모으지 않고 한 줄씩 읽어 바로 넘긴다. 글자가 하나씩 나오는 동작을 유지한다. */
	private static final class FillingSource extends ForwardingSource {

		private final BufferedSource upstream;
		private final Defaults defaults;
		private final Buffer pending = new Buffer();

		private FillingSource(final BufferedSource upstream, final Defaults defaults) {
			super(upstream);
			this.upstream = upstream;
			this.defaults = defaults;
		}

		@Override
		public long read(final Buffer sink, final long byteCount) throws IOException {
			if (pending.size() == 0) {
				final String line = upstream.readUtf8Line();
				if (line == null) {
					return -1;
				}
				pending.writeUtf8(fillMissing(line, defaults)).writeByte('\n');
			}
			return pending.read(sink, byteCount);
		}
	}
}
