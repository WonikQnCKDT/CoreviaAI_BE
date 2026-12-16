package org.wonik.aiserver.llm.tool;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ToolResultLimiterTest {

	@Test
	@DisplayName("한도 안의 결과는 그대로 두고, 넘는 결과는 표시를 붙여 자른다")
	void keepsShortAndCutsLong() {
		final ToolResultLimiter limiter = new ToolResultLimiter(16);

		assertThat(limiter.limit(null)).isEmpty();
		assertThat(limiter.limit("1234567890123456")).isEqualTo("1234567890123456");
		assertThat(limiter.limit("12345678901234567")).isEqualTo("1234…[truncated]");
	}
}
