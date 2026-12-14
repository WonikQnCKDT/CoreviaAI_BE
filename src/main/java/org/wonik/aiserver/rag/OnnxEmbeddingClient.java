package org.wonik.aiserver.rag;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;

/**
 * bge-m3 임베딩을 애플리케이션 안에서 ONNX Runtime으로 계산한다(FR-KB-03). ONNX·토크나이저 라이브러리는 이 클래스만 쓴다.
 * <p>
 * 의미 검색을 켰을 때(app.ai.rag.enabled=true)만 만들어진다. 모델(약 2GB)은 서버가 다 뜬 뒤 별도 스레드에서 불러오므로
 * 서버 시작과 질문 응답을 막지 않고, 불러오기 전이나 실패하면 {@link #isAvailable()}이 false라 키워드 검색이 쓰인다.
 * 불러오기 전에 모델·토크나이저 파일의 SHA-256 지문을 확인하고(조작된 모델 방지), 토크나이저는 서버 폴더의 tokenizer.json만 읽는다.
 * <p>
 * CPU를 혼자 쓰지 않도록 계산 스레드 수와 동시 요청 수를 제한한다. 결과 벡터는 길이 1로 맞춰(L2 정규화) 코사인 유사도에 바로 쓴다.
 * 모델 출력은 dense_vecs(문장 벡터)를 우선 쓰고, 토큰별 출력(last_hidden_state)만 있으면 첫 토큰(CLS)을 쓴다(bge 계열 방식).
 */
@Component
@ConditionalOnProperty(name = "app.ai.rag.enabled", havingValue = "true")
@EnableConfigurationProperties(AiEmbeddingProperties.class)
public class OnnxEmbeddingClient implements EmbeddingClient {

	private static final Logger log = LoggerFactory.getLogger(OnnxEmbeddingClient.class);

	/** 모델 출력 이름. 앞에 있을수록 먼저 쓴다 */
	static final List<String> OUTPUT_PREFERENCE = List.of(
		"dense_vecs", "sentence_embedding", "last_hidden_state", "token_embeddings");

	private final AiEmbeddingProperties properties;
	private final Semaphore permits;
	private final AtomicBoolean loadStarted = new AtomicBoolean();
	private volatile LoadedModel model;

	public OnnxEmbeddingClient(final AiEmbeddingProperties properties) {
		this.properties = properties;
		this.permits = new Semaphore(properties.maxConcurrent(), true);
	}

	/** 서버가 다 뜬 뒤 모델을 별도 스레드에서 불러온다. 실패해도 서버는 그대로 돌고 의미 검색만 꺼진 상태로 남는다. */
	@EventListener(ApplicationReadyEvent.class)
	public void loadInBackground() {
		if (!properties.isConfigured()) {
			log.warn("임베딩 모델 폴더(app.ai.embedding.model-dir)가 비어 있어 의미 검색을 쓰지 않습니다.");
			return;
		}
		if (!loadStarted.compareAndSet(false, true)) {
			return;
		}
		final Thread loader = new Thread(this::load, "embedding-model-loader");
		loader.setDaemon(true);
		loader.start();
	}

	void load() {
		HuggingFaceTokenizer tokenizer = null;
		try {
			ModelFileVerifier.verifyRequired(properties.modelPath(), properties.modelSha256());
			ModelFileVerifier.verifyOptional(properties.modelDataPath(), properties.modelDataSha256());
			ModelFileVerifier.verifyRequired(properties.tokenizerPath(), properties.tokenizerSha256());
			tokenizer = HuggingFaceTokenizer.builder()
				.optTokenizerPath(properties.tokenizerPath())
				.optMaxLength(properties.maxTokens())
				.optTruncation(true)
				.optPadding(true)
				.build();
			final OrtEnvironment environment = OrtEnvironment.getEnvironment();
			final OrtSession session;
			try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
				options.setIntraOpNumThreads(properties.intraOpThreads());
				options.setInterOpNumThreads(1);
				session = environment.createSession(properties.modelPath().toString(), options);
			}
			final String outputName = chooseOutput(session.getOutputNames());
			model = new LoadedModel(environment, session, tokenizer, outputName, Set.copyOf(session.getInputNames()));
			log.info("임베딩 모델을 불러왔습니다. output={}, dimension={}", outputName, properties.dimension());
		} catch (IOException | OrtException | RuntimeException e) {
			if (tokenizer != null) {
				tokenizer.close();
			}
			log.error("임베딩 모델을 불러오지 못해 의미 검색을 쓰지 않습니다. reason={}", describe(e));
		}
	}

	@Override
	public boolean isAvailable() {
		return model != null;
	}

	@Override
	public int dimension() {
		return properties.dimension();
	}

	@Override
	public List<float[]> embed(final List<String> texts) {
		if (texts == null || texts.isEmpty()) {
			return List.of();
		}
		final LoadedModel current = model;
		if (current == null) {
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}
		final boolean acquired;
		try {
			acquired = permits.tryAcquire(properties.queryTimeout().toMillis(), TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CustomException(ErrorCode.AI_NOT_READY, e);
		}
		if (!acquired) {
			throw new CustomException(ErrorCode.AI_TIMEOUT);
		}
		try {
			final List<float[]> vectors = new ArrayList<>(texts.size());
			for (int from = 0; from < texts.size(); from += properties.batchSize()) {
				final List<String> batch = texts.subList(from, Math.min(texts.size(), from + properties.batchSize()));
				vectors.addAll(embedBatch(current, batch));
			}
			return vectors;
		} catch (OrtException e) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED, e);
		} finally {
			permits.release();
		}
	}

	private List<float[]> embedBatch(final LoadedModel current, final List<String> batch) throws OrtException {
		final Encoding[] encodings = current.tokenizer().batchEncode(batch);
		final long[][] ids = new long[encodings.length][];
		final long[][] mask = new long[encodings.length][];
		for (int i = 0; i < encodings.length; i++) {
			ids[i] = encodings[i].getIds();
			mask[i] = encodings[i].getAttentionMask();
		}
		final Map<String, OnnxTensor> inputs = new HashMap<>();
		try {
			inputs.put("input_ids", OnnxTensor.createTensor(current.environment(), ids));
			inputs.put("attention_mask", OnnxTensor.createTensor(current.environment(), mask));
			if (current.inputNames().contains("token_type_ids")) {
				inputs.put("token_type_ids", OnnxTensor.createTensor(current.environment(), new long[ids.length][ids[0].length]));
			}
			try (OrtSession.Result result = current.session().run(inputs)) {
				final OnnxValue output = result.get(current.outputName())
					.orElseThrow(() -> new CustomException(ErrorCode.AI_GENERATION_FAILED));
				return toVectors(output.getValue(), batch.size(), properties.dimension());
			}
		} finally {
			inputs.values().forEach(OnnxTensor::close);
		}
	}

	/** 출력 이름 중 문장 벡터를 우선 고른다. 아는 이름이 없으면 첫 출력을 쓴다. */
	static String chooseOutput(final Set<String> outputNames) {
		for (final String preferred : OUTPUT_PREFERENCE) {
			if (outputNames.contains(preferred)) {
				return preferred;
			}
		}
		return outputNames.stream().findFirst()
			.orElseThrow(() -> new IllegalStateException("모델 출력이 없습니다"));
	}

	/**
	 * 모델 출력을 글마다 하나의 벡터로 바꾼다. [글 수][차원]이면 그대로, [글 수][토큰 수][차원]이면 첫 토큰(CLS)을 쓴다.
	 * 개수·길이가 맞지 않거나 모양이 다르면 502(AI_GENERATION_FAILED)로 본다.
	 */
	static List<float[]> toVectors(final Object value, final int expectedCount, final int dimension) {
		final List<float[]> raw = new ArrayList<>(expectedCount);
		if (value instanceof float[][] pooled) {
			raw.addAll(List.of(pooled));
		} else if (value instanceof float[][][] tokens) {
			for (final float[][] sequence : tokens) {
				if (sequence.length == 0) {
					throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
				}
				raw.add(sequence[0]);
			}
		} else {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		if (raw.size() != expectedCount) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		final List<float[]> vectors = new ArrayList<>(raw.size());
		for (final float[] vector : raw) {
			if (vector.length != dimension) {
				throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
			}
			vectors.add(normalize(vector));
		}
		return vectors;
	}

	/** 길이 1로 맞춘다(L2 정규화). 길이가 0이거나 숫자가 아니면 502로 본다. */
	static float[] normalize(final float[] vector) {
		double sum = 0;
		for (final float x : vector) {
			sum += (double) x * x;
		}
		final double norm = Math.sqrt(sum);
		if (norm == 0 || !Double.isFinite(norm)) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		final float[] normalized = new float[vector.length];
		for (int i = 0; i < vector.length; i++) {
			normalized[i] = (float) (vector[i] / norm);
		}
		return normalized;
	}

	/** 로그에는 지문 검사 메시지(파일 이름만 담김) 또는 예외 종류만 남기고, 서버 경로가 담길 수 있는 다른 메시지는 남기지 않는다. */
	private static String describe(final Exception e) {
		return e instanceof IllegalStateException ? e.getMessage() : e.getClass().getSimpleName();
	}

	@PreDestroy
	void close() {
		final LoadedModel current = model;
		model = null;
		if (current == null) {
			return;
		}
		current.tokenizer().close();
		try {
			current.session().close();
		} catch (OrtException e) {
			log.warn("임베딩 모델을 닫지 못했습니다. reason={}", e.getClass().getSimpleName());
		}
	}

	private record LoadedModel(
		OrtEnvironment environment,
		OrtSession session,
		HuggingFaceTokenizer tokenizer,
		String outputName,
		Set<String> inputNames
	) {
	}
}
