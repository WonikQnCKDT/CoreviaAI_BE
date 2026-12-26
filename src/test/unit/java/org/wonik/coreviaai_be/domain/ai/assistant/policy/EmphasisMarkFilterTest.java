package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 답변 조각에서 강조 기호만 빠지고 나머지 글자는 그대로인지 확인한다. */
class EmphasisMarkFilterTest {

	@Test
	@DisplayName("한 조각 안의 강조 기호를 뺀다")
	void removesEmphasisInOneChunk() {
		assertThat(filter("- **권한 설계**: 진척률 60%")).isEqualTo("- 권한 설계: 진척률 60%");
	}

	@Test
	@DisplayName("두 조각에 나뉘어 온 강조 기호도 뺀다")
	void removesEmphasisSplitAcrossChunks() {
		assertThat(filter("- *", "*권한", " 설계*", "*: 60%")).isEqualTo("- 권한 설계: 60%");
	}

	@Test
	@DisplayName("하나만 쓴 별표는 그대로 둔다")
	void keepsSingleStar() {
		assertThat(filter("2 * 3 = 6")).isEqualTo("2 * 3 = 6");
		assertThat(filter("2 *", " 3 = 6")).isEqualTo("2 * 3 = 6");
	}

	@Test
	@DisplayName("별표 하나로 끝난 답변도 마지막 글자를 잃지 않는다")
	void keepsLastStar() {
		assertThat(filter("비고 *")).isEqualTo("비고 *");
	}

	@Test
	@DisplayName("빈 조각과 null은 빈 글자로 돌려준다")
	void returnsEmptyForNoText() {
		final EmphasisMarkFilter filter = new EmphasisMarkFilter();

		assertThat(filter.accept(null)).isEmpty();
		assertThat(filter.accept("")).isEmpty();
		assertThat(filter.finish()).isEmpty();
	}

	private static String filter(final String... chunks) {
		final EmphasisMarkFilter filter = new EmphasisMarkFilter();
		final StringBuilder answer = new StringBuilder();
		for (final String chunk : List.of(chunks)) {
			answer.append(filter.accept(chunk));
		}
		return answer.append(filter.finish()).toString();
	}
}
