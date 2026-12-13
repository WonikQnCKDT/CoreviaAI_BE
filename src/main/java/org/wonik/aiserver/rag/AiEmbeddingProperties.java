package org.wonik.aiserver.rag;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 애플리케이션 안에서 bge-m3 임베딩을 돌리는 설정(app.ai.embedding.*, FR-KB-03).
 * 모델 파일은 git에 넣지 않고 서버 폴더(modelDir)에 둔다. 파일은 BAAI 공식 저장소(BAAI/bge-m3)의 onnx 폴더 것을 쓴다.
 * 조작된 모델을 불러오지 않도록, 적어 둔 SHA-256 지문과 실제 파일의 지문이 모두 같을 때만 불러온다.
 * modelDir이 비어 있으면 임베딩을 쓰지 않고, 호출한 쪽은 기존 키워드 검색을 쓴다.
 *
 * @param modelDir         모델 폴더. model.onnx, model.onnx_data, tokenizer.json이 들어 있다
 * @param modelSha256      model.onnx의 SHA-256(16진수)
 * @param modelDataSha256  model.onnx_data의 SHA-256(16진수). 파일이 없는 모델이면 비워 둔다
 * @param tokenizerSha256  tokenizer.json의 SHA-256(16진수)
 * @param dimension        벡터 길이. document_chunks.embedding 차원과 같아야 한다(bge-m3는 1024)
 * @param maxTokens        글 하나에서 읽는 최대 토큰 수. 넘으면 뒤를 잘라 낸다
 * @param batchSize        한 번에 벡터로 바꾸는 글 수
 * @param intraOpThreads   모델 계산에 쓰는 CPU 스레드 수. 다른 기능이 느려지지 않도록 작게 둔다
 * @param maxConcurrent    동시에 처리하는 요청 수의 상한
 * @param queryTimeout     질문 하나를 벡터로 바꿀 때 기다리는 시간. 넘으면 실패로 보고 키워드 검색으로 대신한다(NFR-03)
 */
@ConfigurationProperties(prefix = "app.ai.embedding")
public record AiEmbeddingProperties(
	String modelDir,
	String modelSha256,
	String modelDataSha256,
	String tokenizerSha256,
	@DefaultValue("1024") int dimension,
	@DefaultValue("1024") int maxTokens,
	@DefaultValue("8") int batchSize,
	@DefaultValue("2") int intraOpThreads,
	@DefaultValue("2") int maxConcurrent,
	@DefaultValue("5s") Duration queryTimeout) {

	/** BAAI/bge-m3 onnx 폴더의 파일 이름 */
	public static final String MODEL_FILE = "model.onnx";
	public static final String MODEL_DATA_FILE = "model.onnx_data";
	public static final String TOKENIZER_FILE = "tokenizer.json";

	public AiEmbeddingProperties {
		requirePositive(dimension, "dimension");
		requirePositive(maxTokens, "maxTokens");
		requirePositive(batchSize, "batchSize");
		requirePositive(intraOpThreads, "intraOpThreads");
		requirePositive(maxConcurrent, "maxConcurrent");
		if (queryTimeout == null || queryTimeout.isZero() || queryTimeout.isNegative()) {
			throw new IllegalArgumentException("queryTimeout은 0보다 커야 한다");
		}
	}

	/** 모델 폴더가 지정돼 있어야 임베딩을 시도한다. 파일·지문 확인은 불러올 때 한다. */
	public boolean isConfigured() {
		return modelDir != null && !modelDir.isBlank();
	}

	public Path modelPath() {
		return Path.of(modelDir.strip(), MODEL_FILE);
	}

	public Path modelDataPath() {
		return Path.of(modelDir.strip(), MODEL_DATA_FILE);
	}

	public Path tokenizerPath() {
		return Path.of(modelDir.strip(), TOKENIZER_FILE);
	}

	private static void requirePositive(final int value, final String name) {
		if (value <= 0) {
			throw new IllegalArgumentException(name + "은 0보다 커야 한다");
		}
	}
}

