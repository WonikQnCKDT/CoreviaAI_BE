package org.wonik.aiserver.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class OnnxEmbeddingClientTest {

	@Test
	@DisplayName("모델 출력 중 문장 벡터(dense_vecs)를 먼저 고르고, 없으면 토큰별 출력, 모르는 이름이면 첫 출력을 고른다")
	void choosesOutput() {
		assertThat(OnnxEmbeddingClient.chooseOutput(names("colbert_vecs", "dense_vecs", "sparse_vecs")))
			.isEqualTo("dense_vecs");
		assertThat(OnnxEmbeddingClient.chooseOutput(names("last_hidden_state", "pooler_output")))
			.isEqualTo("last_hidden_state");
		assertThat(OnnxEmbeddingClient.chooseOutput(names("output_0"))).isEqualTo("output_0");
	}

	@Test
	@DisplayName("벡터 길이를 1로 맞추고, 길이가 0이거나 숫자가 아니면 502")
	void normalizes() {
		final float[] normalized = OnnxEmbeddingClient.normalize(new float[] {3, 4});

		assertThat(normalized[0]).isCloseTo(0.6f, within(1e-6f));
		assertThat(normalized[1]).isCloseTo(0.8f, within(1e-6f));
		assertGenerationFailed(() -> OnnxEmbeddingClient.normalize(new float[] {0, 0}));
		assertGenerationFailed(() -> OnnxEmbeddingClient.normalize(new float[] {Float.NaN, 1}));
	}

	@Test
	@DisplayName("[글 수][차원] 출력은 그대로, [글 수][토큰 수][차원] 출력은 첫 토큰(CLS)을 쓴다")
	void readsPooledAndTokenOutputs() {
		final List<float[]> pooled = OnnxEmbeddingClient.toVectors(new float[][] {{3, 4}, {0, 2}}, 2, 2);
		final List<float[]> tokens = OnnxEmbeddingClient.toVectors(new float[][][] {{{3, 4}, {9, 9}}}, 1, 2);

		assertThat(pooled).hasSize(2);
		assertThat(pooled.get(1)[1]).isCloseTo(1f, within(1e-6f));
		assertThat(tokens.get(0)[0]).isCloseTo(0.6f, within(1e-6f));
	}

	@Test
	@DisplayName("길이·개수가 맞지 않거나, 모양이 다르거나, 토큰이 없으면 502")
	void rejectsUnexpectedOutputs() {
		assertGenerationFailed(() -> OnnxEmbeddingClient.toVectors(new float[][] {{1, 2, 3}}, 1, 2));
		assertGenerationFailed(() -> OnnxEmbeddingClient.toVectors(new float[][] {{1, 2}}, 2, 2));
		assertGenerationFailed(() -> OnnxEmbeddingClient.toVectors(new long[][] {{1}}, 1, 1));
		assertGenerationFailed(() -> OnnxEmbeddingClient.toVectors(new float[][][] {{}}, 1, 2));
	}

	@Test
	@DisplayName("모델 폴더가 설정되지 않으면 불러오지 않고 사용 불가로 남는다")
	void staysUnavailableWithoutModelDir() {
		final OnnxEmbeddingClient client = new OnnxEmbeddingClient(properties());

		client.loadInBackground();

		assertThat(client.isAvailable()).isFalse();
		assertThat(client.dimension()).isEqualTo(1024);
	}

	@Test
	@DisplayName("빈 목록은 빈 결과, 모델을 불러오기 전에 부르면 503(AI_NOT_READY)")
	void emptyInputAndNotReady() {
		final OnnxEmbeddingClient client = new OnnxEmbeddingClient(properties());

		assertThat(client.embed(List.of())).isEmpty();
		assertThatThrownBy(() -> client.embed(List.of("질문")))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.AI_NOT_READY);
	}

	private static AiEmbeddingProperties properties() {
		return new AiEmbeddingProperties(null, null, null, null, 1024, 1024, 8, 2, 2, Duration.ofSeconds(5));
	}

	private static Set<String> names(final String... names) {
		return new LinkedHashSet<>(List.of(names));
	}

	private static void assertGenerationFailed(final ThrowingCallable call) {
		assertThatThrownBy(call)
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.AI_GENERATION_FAILED);
	}
}
